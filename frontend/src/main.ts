import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';

function dismissBootSplash(): void {
  if (typeof document === 'undefined') {
    return;
  }
  const splash = document.getElementById('od-boot-splash');
  if (!splash) {
    return;
  }

  const remainingMs = Math.max(0, 550 - performance.now());
  window.setTimeout(() => {
    requestAnimationFrame(() => {
      splash.classList.add('is-ready');
      window.setTimeout(() => splash.remove(), 440);
    });
  }, remainingMs);
}

bootstrapApplication(App, appConfig)
  .then(() => dismissBootSplash())
  .catch((err) => console.error(err));
