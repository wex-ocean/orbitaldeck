import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthStore } from '../../core/auth/auth.store';
import { ProblemDetail } from '../../core/models/telemetry.models';
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';

@Component({
  selector: 'app-auth-modal',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (authStore.authModalOpen()) {
      <div class="modal-backdrop" (click)="authStore.closeAuthModal()">
        <section
          class="hud-panel hud-panel--elevated modal-card"
          role="dialog"
          aria-modal="true"
          aria-labelledby="auth-modal-title"
          (click)="$event.stopPropagation()"
        >
          <header class="modal-header">
            <div>
              <span class="telemetry-badge telemetry-badge--nasa">ORBITALDECK ACCESS</span>
              <h2 id="auth-modal-title" class="modal-title">
                @if (authStore.isAuthenticated()) {
                  Operator Profile
                } @else if (mode() === 'login') {
                  Operator Sign-In
                } @else {
                  Register Operator
                }
              </h2>
            </div>
            <button
              type="button"
              class="od-btn close-btn"
              aria-label="Close authentication modal"
              (click)="authStore.closeAuthModal()"
            >
              ✕
            </button>
          </header>

          @if (authStore.isAuthenticated() && authStore.user(); as operator) {
            <div class="profile-summary">
              <div class="profile-row">
                <span class="profile-label">Callsign</span>
                <span class="mono-metric">{{ operator.displayName }}</span>
              </div>
              <div class="profile-row">
                <span class="profile-label">Email</span>
                <span class="mono-metric">{{ operator.email }}</span>
              </div>
              <div class="profile-row">
                <span class="profile-label">Operator ID</span>
                <span class="mono-metric">{{ operator.userId }}</span>
              </div>
              <div class="modal-actions">
                <button type="button" class="od-btn od-btn--danger" (click)="handleLogout()">
                  Sign Out
                </button>
              </div>
            </div>
          } @else {
            <div class="mode-tabs" role="tablist">
              <button
                type="button"
                role="tab"
                [class.is-active]="mode() === 'login'"
                (click)="switchMode('login')"
              >
                Sign In
              </button>
              <button
                type="button"
                role="tab"
                [class.is-active]="mode() === 'register'"
                (click)="switchMode('register')"
              >
                Register
              </button>
            </div>

            <form [formGroup]="form" (ngSubmit)="submit()" class="auth-form">
              @if (mode() === 'register') {
                <label class="field">
                  <span>Display Name</span>
                  <input
                    class="od-input"
                    type="text"
                    formControlName="displayName"
                    placeholder="Flight Director"
                    autocomplete="name"
                  />
                </label>
              }

              <label class="field">
                <span>Email</span>
                <input
                  class="od-input"
                  type="email"
                  formControlName="email"
                  placeholder="operator@orbitaldeck.space"
                  autocomplete="email"
                />
              </label>

              <label class="field">
                <span>Password</span>
                <input
                  class="od-input"
                  type="password"
                  formControlName="password"
                  placeholder="Minimum 8 characters"
                  [autocomplete]="mode() === 'login' ? 'current-password' : 'new-password'"
                />
              </label>

              @if (errorMessage(); as error) {
                <p class="form-error" role="alert">{{ error }}</p>
              }

              <div class="modal-actions">
                <button
                  type="button"
                  class="od-btn"
                  (click)="authStore.closeAuthModal()"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  class="od-btn od-btn--primary"
                  [disabled]="submitting() || form.invalid"
                >
                  @if (submitting()) {
                    Authenticating...
                  } @else if (mode() === 'login') {
                    Establish Link
                  } @else {
                    Create Operator
                  }
                </button>
              </div>
            </form>
          }
        </section>
      </div>
    }
  `,
  styles: `
    .modal-backdrop {
      position: fixed;
      inset: 0;
      z-index: 1200;
      display: grid;
      place-items: center;
      padding: 1.25rem;
      background: rgba(4, 4, 10, 0.82);
    }

    .modal-card {
      width: min(100%, 440px);
      padding: 1.5rem;
      display: flex;
      flex-direction: column;
      gap: 1.15rem;
      background: var(--bg-elevated);
      border-color: var(--border-violet);
    }

    .modal-header {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 1rem;
    }

    .modal-title {
      margin-top: 0.5rem;
      font-size: 1.32rem;
      color: var(--text-primary);
    }

    .close-btn {
      padding: 0.35rem 0.65rem;
    }

    .mode-tabs {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.35rem;
      padding: 0.25rem;
      border-radius: var(--od-radius-sm);
      background: var(--bg-input);
      border: 1px solid var(--border-subtle);

      button {
        padding: 0.5rem;
        border: 1px solid transparent;
        border-radius: 4px;
        background: transparent;
        color: var(--text-secondary);
        font-weight: 600;
        font-size: 0.84rem;
        cursor: pointer;
        transition:
          background-color 150ms ease,
          color 150ms ease,
          border-color 150ms ease;

        &:hover:not(.is-active) {
          color: var(--text-primary);
          background: rgba(255, 255, 255, 0.03);
        }

        &.is-active {
          background: #2563eb;
          border-color: rgba(147, 197, 253, 0.32);
          color: #ffffff;
        }
      }
    }

    .auth-form,
    .profile-summary {
      display: flex;
      flex-direction: column;
      gap: 0.95rem;
    }

    .field {
      display: flex;
      flex-direction: column;
      gap: 0.38rem;

      span {
        font-size: 0.78rem;
        font-weight: 500;
        color: var(--text-secondary);
      }
    }

    .profile-row {
      display: flex;
      justify-content: space-between;
      gap: 1rem;
      padding: 0.65rem 0.8rem;
      border-radius: var(--od-radius-sm);
      background: var(--bg-input);
      border: 1px solid var(--border-subtle);
      font-size: 0.82rem;
      color: var(--text-primary);
    }

    .profile-label {
      color: var(--text-muted);
      text-transform: uppercase;
      letter-spacing: 0.06em;
      font-size: 0.7rem;
    }

    .form-error {
      margin: 0;
      padding: 0.65rem 0.8rem;
      border-radius: var(--od-radius-sm);
      border: 1px solid rgba(244, 63, 94, 0.4);
      background: var(--status-hazard-tint);
      color: #fda4af;
      font-size: 0.82rem;
    }

    .modal-actions {
      display: flex;
      justify-content: flex-end;
      gap: 0.65rem;
      margin-top: 0.25rem;
    }
  `,
})
export class AuthModalComponent {
  protected readonly authStore = inject(AuthStore);
  private readonly telemetryStatus = inject(TelemetryStatusStore);
  private readonly fb = inject(FormBuilder);

  protected readonly mode = signal<'login' | 'register'>('login');
  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly form = this.fb.nonNullable.group({
    displayName: [''],
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required, Validators.minLength(8)]],
  });

  protected switchMode(nextMode: 'login' | 'register'): void {
    this.mode.set(nextMode);
    this.errorMessage.set(null);

    const displayNameControl = this.form.controls.displayName;
    if (nextMode === 'register') {
      displayNameControl.setValidators([Validators.required, Validators.minLength(2)]);
    } else {
      displayNameControl.clearValidators();
      displayNameControl.setValue('');
    }
    displayNameControl.updateValueAndValidity();
  }

  protected submit(): void {
    if (this.form.invalid || this.submitting()) {
      return;
    }

    this.submitting.set(true);
    this.errorMessage.set(null);

    const { email, password, displayName } = this.form.getRawValue();
    const request$ =
      this.mode() === 'login'
        ? this.authStore.login({ email, password })
        : this.authStore.register({ email, password, displayName });

    request$.subscribe({
      next: (response) => {
        this.submitting.set(false);
        this.form.reset();
        this.authStore.closeAuthModal();
        this.telemetryStatus.pushToast({
          severity: 'info',
          title: 'Operator Authenticated',
          message: `Welcome aboard, ${response.displayName}.`,
        });
      },
      error: (err: unknown) => {
        this.submitting.set(false);
        this.errorMessage.set(resolveErrorMessage(err));
      },
    });
  }

  protected handleLogout(): void {
    this.authStore.logout();
    this.authStore.closeAuthModal();
    this.telemetryStatus.pushToast({
      severity: 'info',
      title: 'Session Closed',
      message: 'Operator JWT session cleared.',
    });
  }
}

function resolveErrorMessage(err: unknown): string {
  if (err instanceof HttpErrorResponse && typeof err.error === 'object' && err.error !== null) {
    const problem = err.error as ProblemDetail;
    if (problem.errors) {
      return Object.values(problem.errors).join(' ');
    }
    if (problem.detail) {
      return problem.detail;
    }
  }
  return 'Authentication request failed. Check your credentials and try again.';
}
