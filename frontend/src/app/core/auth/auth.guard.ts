import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { TelemetryStatusStore } from '../telemetry/telemetry-status.store';
import { AuthStore } from './auth.store';

export const authGuard: CanActivateFn = () => {
  const authStore = inject(AuthStore);
  if (authStore.isAuthenticated()) {
    return true;
  }

  inject(TelemetryStatusStore).pushToast({
    severity: 'info',
    title: 'Operator Sign-In Required',
    message: 'Sign in with your OrbitalDeck operator account to manage your watchlist.',
  });
  authStore.openAuthModal();

  return inject(Router).createUrlTree(['/asteroids']);
};
