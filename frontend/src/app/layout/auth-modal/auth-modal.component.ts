import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthStore } from '../../core/auth/auth.store';
import {
  extractHttpErrorDetails,
  formatUtcTimestamp,
} from '../../core/telemetry/retry-format.util';
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';
import { WatchlistAlertsStore } from '../../core/telemetry/watchlist-alerts.store';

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
            <div class="modal-brand-row">
              <svg viewBox="0 0 64 64" class="modal-crest-svg" aria-hidden="true">
                <defs>
                  <radialGradient id="odModalLogoFill" cx="40%" cy="34%" r="68%">
                    <stop offset="0%" stop-color="#2E1065" />
                    <stop offset="58%" stop-color="#13092B" />
                    <stop offset="100%" stop-color="#05050D" />
                  </radialGradient>
                  <linearGradient id="odModalLogoRing" x1="0%" y1="0%" x2="100%" y2="100%">
                    <stop offset="0%" stop-color="#38BDF8" />
                    <stop offset="52%" stop-color="#6366F1" />
                    <stop offset="100%" stop-color="#7C3AED" />
                  </linearGradient>
                  <radialGradient id="odModalLogoCore" cx="38%" cy="35%" r="65%">
                    <stop offset="0%" stop-color="#38BDF8" />
                    <stop offset="56%" stop-color="#2563EB" />
                    <stop offset="100%" stop-color="#5B21B6" />
                  </radialGradient>
                  <radialGradient id="odModalSkyHalo" cx="50%" cy="50%" r="50%">
                    <stop offset="0%" stop-color="#E0F2FE" />
                    <stop offset="50%" stop-color="#60A5FA" stop-opacity="0.65" />
                    <stop offset="100%" stop-color="#38BDF8" stop-opacity="0" />
                  </radialGradient>
                  <radialGradient id="odModalVioletHalo" cx="50%" cy="50%" r="50%">
                    <stop offset="0%" stop-color="#F3E8FF" />
                    <stop offset="50%" stop-color="#C084FC" stop-opacity="0.65" />
                    <stop offset="100%" stop-color="#A855F7" stop-opacity="0" />
                  </radialGradient>
                </defs>
                <circle
                  cx="32"
                  cy="32"
                  r="29.5"
                  fill="url(#odModalLogoFill)"
                  stroke="url(#odModalLogoRing)"
                  stroke-width="1.5"
                />
                <circle
                  cx="32"
                  cy="32"
                  r="25"
                  fill="none"
                  stroke="rgba(99, 102, 241, 0.25)"
                  stroke-width="0.75"
                />
                <circle
                  cx="32"
                  cy="32"
                  r="20"
                  fill="none"
                  stroke="rgba(56, 189, 248, 0.42)"
                  stroke-width="1"
                />
                <circle
                  cx="32"
                  cy="32"
                  r="13.5"
                  fill="none"
                  stroke="rgba(139, 92, 246, 0.45)"
                  stroke-width="1"
                  stroke-dasharray="2.5 2.5"
                />
                <circle
                  cx="32"
                  cy="32"
                  r="6.5"
                  fill="url(#odModalLogoCore)"
                  stroke="#7DD3FC"
                  stroke-width="1"
                />
                <g class="modal-orbit-rotor modal-orbit-rotor--cyan">
                  <circle cx="52" cy="32" r="5" fill="url(#odModalSkyHalo)" />
                  <circle cx="52" cy="32" r="2.4" fill="#38BDF8" />
                </g>
                <g class="modal-orbit-rotor modal-orbit-rotor--violet">
                  <circle cx="18.5" cy="32" r="3.8" fill="url(#odModalVioletHalo)" />
                  <circle cx="18.5" cy="32" r="1.9" fill="#A855F7" />
                  <circle cx="18.5" cy="32" r="0.85" fill="#C084FC" />
                </g>
              </svg>
              <div>
                <span class="modal-brand-name">OrbitalDeck account</span>
                <h2 id="auth-modal-title" class="modal-title">
                  @if (authStore.isAuthenticated()) {
                    Account Profile
                  } @else if (mode() === 'login') {
                    Sign In
                  } @else {
                    Create Account
                  }
                </h2>
              </div>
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
                <span class="profile-label">Name</span>
                <span class="mono-metric">{{ operator.displayName }}</span>
              </div>
              <div class="profile-row">
                <span class="profile-label">Email</span>
                <span class="mono-metric">{{ operator.email }}</span>
              </div>
              <div class="profile-row">
                <span class="profile-label">User ID</span>
                <span class="mono-metric">{{ operator.userId }}</span>
              </div>
              @if (operator.createdAt) {
                <div class="profile-row">
                  <span class="profile-label">Created</span>
                  <span class="mono-metric">{{ formatCreatedAt(operator.createdAt) }}</span>
                </div>
              }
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
                Create Account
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
                    placeholder="Alex Rivera"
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
                <p
                  class="form-error"
                  [class.form-error--rate-limit]="isRateLimitedError()"
                  role="alert"
                >
                  {{ error }}
                </p>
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
                    {{ mode() === 'login' ? 'Signing in...' : 'Creating account...' }}
                  } @else if (mode() === 'login') {
                    Sign In
                  } @else {
                    Create Account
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
      background: rgba(2, 2, 7, 0.86);
      backdrop-filter: blur(8px);
      -webkit-backdrop-filter: blur(8px);
      animation: odBackdropIn 320ms var(--ease-smooth);
    }

    .modal-card {
      width: min(100%, 440px);
      padding: 1.5rem;
      display: flex;
      flex-direction: column;
      gap: 1.15rem;
      background: #0e0e1b;
      border: 1px solid rgba(99, 102, 241, 0.3);
      border-radius: 10px;
      box-shadow:
        0 24px 64px rgba(0, 0, 0, 0.75),
        inset 0 1px 0 rgba(255, 255, 255, 0.05);
      animation: odModalIn 380ms var(--ease-smooth);
    }

    .modal-header {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 1rem;
    }

    .modal-brand-row {
      display: flex;
      align-items: center;
      gap: 0.8rem;
    }

    .modal-crest-svg {
      width: 44px;
      height: 44px;
      flex-shrink: 0;
      overflow: visible;
    }

    .modal-orbit-rotor {
      transform-box: view-box;
      transform-origin: 32px 32px;
      will-change: transform;
    }

    .modal-orbit-rotor--cyan {
      animation: odModalOrbitCw 10s linear infinite;
    }

    .modal-orbit-rotor--violet {
      animation: odModalOrbitCcw 16s linear infinite;
    }

    .modal-brand-name {
      display: block;
      font-size: 0.75rem;
      font-weight: 500;
      color: #94a3b8;
    }

    .modal-title {
      margin-top: 0.15rem;
      font-size: 1.32rem;
      color: #f8fafc;
      opacity: 1;
    }

    .close-btn {
      padding: 0.35rem 0.65rem;
    }

    .mode-tabs {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.35rem;
      padding: 0.25rem;
      border-radius: 6px;
      background: #06060c;
      border: 1px solid var(--border-subtle);

      button {
        padding: 0.5rem;
        border: 1px solid transparent;
        border-radius: 4px;
        background: transparent;
        color: #cbd5e1;
        font-weight: 600;
        font-size: 0.84rem;
        cursor: pointer;
        transition:
          background-color 340ms var(--ease-smooth),
          color 340ms var(--ease-smooth),
          border-color 340ms var(--ease-smooth);

        &:hover:not(.is-active) {
          color: #f8fafc;
          background: rgba(255, 255, 255, 0.04);
        }

        &.is-active {
          background: var(--accent-blue);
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
        color: #94a3b8;
      }
    }

    .profile-row {
      display: flex;
      justify-content: space-between;
      gap: 1rem;
      padding: 0.65rem 0.8rem;
      border-radius: 6px;
      background: #06060c;
      border: 1px solid var(--border-subtle);
      font-size: 0.82rem;
      color: #f8fafc;
    }

    .profile-label {
      color: #94a3b8;
      font-size: 0.75rem;
    }

    .form-error {
      margin: 0;
      padding: 0.65rem 0.8rem;
      border-radius: 6px;
      border: 1px solid rgba(244, 63, 94, 0.4);
      background: var(--status-hazard-tint);
      color: #fda4af;
      font-size: 0.82rem;

      &.form-error--rate-limit {
        border-color: rgba(245, 158, 11, 0.45);
        background: var(--status-warning-tint, rgba(245, 158, 11, 0.12));
        color: #fcd34d;
      }
    }

    .modal-actions {
      display: flex;
      justify-content: flex-end;
      gap: 0.65rem;
      margin-top: 0.25rem;

      .od-btn--primary:disabled {
        opacity: 0.78;
        color: #f8fafc;
        border-color: rgba(147, 197, 253, 0.34);
      }
    }

    @keyframes odModalOrbitCw {
      from {
        transform: rotate(0deg);
      }
      to {
        transform: rotate(360deg);
      }
    }

    @keyframes odModalOrbitCcw {
      from {
        transform: rotate(360deg);
      }
      to {
        transform: rotate(0deg);
      }
    }

    @media (prefers-reduced-motion: reduce) {
      .modal-orbit-rotor {
        animation: none;
      }
    }
  `,
})
export class AuthModalComponent {
  protected readonly authStore = inject(AuthStore);
  private readonly telemetryStatus = inject(TelemetryStatusStore);
  private readonly alertsStore = inject(WatchlistAlertsStore);
  private readonly fb = inject(FormBuilder);

  protected readonly mode = signal<'login' | 'register'>('login');
  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly isRateLimitedError = signal(false);

  protected readonly form = this.fb.nonNullable.group({
    displayName: [''],
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required, Validators.minLength(8)]],
  });

  protected switchMode(nextMode: 'login' | 'register'): void {
    this.mode.set(nextMode);
    this.errorMessage.set(null);
    this.isRateLimitedError.set(false);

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
    this.isRateLimitedError.set(false);

    const { email, password, displayName } = this.form.getRawValue();
    const request$ =
      this.mode() === 'login'
        ? this.authStore.login({ email, password })
        : this.authStore.register({ email, password, displayName });

    request$.subscribe({
      next: (response) => {
        this.submitting.set(false);
        this.form.reset();
        this.alertsStore.refreshUnreadCount();
        this.authStore.closeAuthModal();
        this.telemetryStatus.pushToast({
          severity: 'info',
          title: 'Signed In',
          message: `Welcome back, ${response.displayName}.`,
        });
      },
      error: (err: unknown) => {
        this.submitting.set(false);
        this.isRateLimitedError.set(err instanceof HttpErrorResponse && err.status === 429);
        this.errorMessage.set(resolveErrorMessage(err));
      },
    });
  }

  protected handleLogout(): void {
    this.authStore.logout();
    this.alertsStore.clear();
    this.authStore.closeAuthModal();
    this.telemetryStatus.pushToast({
      severity: 'info',
      title: 'Signed Out',
      message: 'Your session has been cleared.',
    });
  }

  protected formatCreatedAt(iso: string): string {
    return formatUtcTimestamp(iso);
  }
}

function resolveErrorMessage(err: unknown): string {
  if (err instanceof HttpErrorResponse) {
    const parsed = extractHttpErrorDetails(err);
    if (err.status === 429) {
      return parsed.detail;
    }
    if (typeof err.error === 'object' && err.error !== null) {
      return parsed.detail;
    }
  }
  return 'Authentication request failed. Check your credentials and try again.';
}
