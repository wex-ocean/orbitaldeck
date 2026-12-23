import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, of, tap } from 'rxjs';
import {
  AuthResponse,
  AuthUser,
  LoginRequest,
  RegisterRequest,
  UserProfileDto,
} from '../models/telemetry.models';

const TOKEN_STORAGE_KEY = 'orbitaldeck.auth.token';
const USER_STORAGE_KEY = 'orbitaldeck.auth.user';

@Injectable({ providedIn: 'root' })
export class AuthStore {
  private readonly http = inject(HttpClient);

  private readonly _token = signal<string | null>(readStorage(TOKEN_STORAGE_KEY));
  private readonly _user = signal<AuthUser | null>(readUserStorage());
  private readonly _authModalOpen = signal(false);

  readonly token = this._token.asReadonly();
  readonly user = this._user.asReadonly();
  readonly authModalOpen = this._authModalOpen.asReadonly();
  readonly isAuthenticated = computed(() => Boolean(this._token() && this._user()));

  login(payload: LoginRequest): Observable<AuthResponse> {
    return this.http.post<AuthResponse>('/api/v1/auth/login', payload).pipe(
      tap((response) => this.persistSession(response))
    );
  }

  register(payload: RegisterRequest): Observable<AuthResponse> {
    return this.http.post<AuthResponse>('/api/v1/auth/register', payload).pipe(
      tap((response) => this.persistSession(response))
    );
  }

  validateSession(): Observable<UserProfileDto | null> {
    if (!this._token()) {
      return of(null);
    }

    return this.http.get<UserProfileDto>('/api/v1/auth/me').pipe(
      tap((profile) => this.persistUser(profile)),
      catchError((error: unknown) => {
        if (error instanceof HttpErrorResponse && error.status === 401) {
          this.logout();
        }
        return of(null);
      })
    );
  }

  logout(): void {
    this._token.set(null);
    this._user.set(null);
    if (typeof localStorage !== 'undefined') {
      localStorage.removeItem(TOKEN_STORAGE_KEY);
      localStorage.removeItem(USER_STORAGE_KEY);
    }
  }

  openAuthModal(): void {
    this._authModalOpen.set(true);
  }

  closeAuthModal(): void {
    this._authModalOpen.set(false);
  }

  private persistSession(response: AuthResponse): void {
    const authUser: AuthUser = {
      userId: response.userId,
      email: response.email,
      displayName: response.displayName,
    };
    this._token.set(response.token);
    this._user.set(authUser);

    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(TOKEN_STORAGE_KEY, response.token);
      localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(authUser));
    }
  }

  private persistUser(profile: UserProfileDto): void {
    const authUser: AuthUser = {
      userId: profile.userId,
      email: profile.email,
      displayName: profile.displayName,
      createdAt: profile.createdAt,
    };
    this._user.set(authUser);

    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(authUser));
    }
  }
}

function readStorage(key: string): string | null {
  if (typeof localStorage === 'undefined') {
    return null;
  }
  return localStorage.getItem(key);
}

function readUserStorage(): AuthUser | null {
  const raw = readStorage(USER_STORAGE_KEY);
  if (!raw) {
    return null;
  }
  try {
    return JSON.parse(raw) as AuthUser;
  } catch {
    return null;
  }
}
