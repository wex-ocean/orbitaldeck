import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { errorInterceptor } from '../interceptors/error.interceptor';
import { TelemetryStatusStore } from '../telemetry/telemetry-status.store';
import { authInterceptor } from './auth.interceptor';
import { AuthStore } from './auth.store';

describe('AuthStore.validateSession', () => {
  let httpMock: HttpTestingController;
  let authStore: AuthStore;
  let telemetryStatus: TelemetryStatusStore;

  beforeEach(() => {
    localStorage.clear();
    localStorage.setItem('orbitaldeck.auth.token', 'stale-jwt');
    localStorage.setItem(
      'orbitaldeck.auth.user',
      JSON.stringify({
        userId: 'u-1',
        email: 'old@orbitaldeck.space',
        displayName: 'Old Name',
      })
    );

    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideHttpClient(withInterceptors([authInterceptor, errorInterceptor])),
        provideHttpClientTesting(),
      ],
    });

    httpMock = TestBed.inject(HttpTestingController);
    authStore = TestBed.inject(AuthStore);
    telemetryStatus = TestBed.inject(TelemetryStatusStore);
  });

  afterEach(() => {
    httpMock.verify();
    localStorage.clear();
  });

  it('hydrates fresh user profile from GET /api/v1/auth/me with bearer token', async () => {
    const promise = firstValueFrom(authStore.validateSession());

    const req = httpMock.expectOne('/api/v1/auth/me');
    expect(req.request.method).toBe('GET');
    expect(req.request.headers.get('Authorization')).toBe('Bearer stale-jwt');

    req.flush({
      userId: 'u-1',
      email: 'fresh@orbitaldeck.space',
      displayName: 'Fresh Operator',
      createdAt: '2026-12-20T08:00:00Z',
    });

    const profile = await promise;
    expect(profile?.displayName).toBe('Fresh Operator');
    expect(authStore.user()?.email).toBe('fresh@orbitaldeck.space');
    expect(authStore.user()?.createdAt).toBe('2026-12-20T08:00:00Z');
  });

  it('silently clears session on 401 from /api/v1/auth/me without pushing an error toast', async () => {
    const promise = firstValueFrom(authStore.validateSession());

    const req = httpMock.expectOne('/api/v1/auth/me');
    req.flush(
      {
        status: 401,
        title: 'Authentication Required',
        detail: 'A valid bearer token is required to access this resource.',
      },
      { status: 401, statusText: 'Unauthorized' }
    );

    const profile = await promise;
    expect(profile).toBeNull();
    expect(authStore.isAuthenticated()).toBe(false);
    expect(localStorage.getItem('orbitaldeck.auth.token')).toBeNull();
    expect(localStorage.getItem('orbitaldeck.auth.user')).toBeNull();
    expect(telemetryStatus.toasts()).toHaveLength(0);
  });
});
