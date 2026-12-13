import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { AuthStore } from '../../core/auth/auth.store';

@Component({
  selector: 'app-watchlist',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="hud-panel feature-stage">
      <header class="stage-header">
        <div>
          <span class="telemetry-badge telemetry-badge--violet">JWT PROTECTED</span>
          <h1>Operator Watchlist &amp; Alerts</h1>
          <p>
            Manage tracked near-Earth asteroids and watched EONET Earth hazard events scoped to
            operator <span class="mono-metric">{{ authStore.user()?.displayName ?? 'Operator' }}</span>.
          </p>
        </div>
        <span class="telemetry-badge telemetry-badge--live">
          <span class="status-dot"></span>
          AUTHORIZED
        </span>
      </header>
      <div class="stage-grid">
        <div class="hud-panel hud-panel--elevated stage-card">
          <span class="mono-metric card-kicker">ASTEROID ALERTS</span>
          <h3>/api/v1/watchlist/asteroids</h3>
          <p>Configure lunar-distance alert thresholds and hazardous object notifications.</p>
        </div>
        <div class="hud-panel hud-panel--elevated stage-card">
          <span class="mono-metric card-kicker">HAZARD TRACKING</span>
          <h3>/api/v1/watchlist/events</h3>
          <p>Pin active EONET events and track status transitions across telemetry refreshes.</p>
        </div>
      </div>
    </section>
  `,
  styles: `
    .feature-stage {
      padding: 1.5rem;
      display: flex;
      flex-direction: column;
      gap: 1.5rem;
    }

    .stage-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 1rem;
      flex-wrap: wrap;

      h1 {
        margin-top: 0.65rem;
        font-size: 1.75rem;
      }

      p {
        margin: 0.45rem 0 0;
        color: var(--od-text-secondary);
        max-width: 66ch;
        line-height: 1.5;
      }
    }

    .stage-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
      gap: 1rem;
    }

    .stage-card {
      padding: 1.15rem;
      display: flex;
      flex-direction: column;
      gap: 0.45rem;

      h3 {
        font-size: 1.05rem;
      }

      p {
        margin: 0;
        font-size: 0.88rem;
        color: var(--od-text-secondary);
      }
    }

    .card-kicker {
      font-size: 0.7rem;
      color: var(--od-accent-cyan);
      letter-spacing: 0.08em;
    }
  `,
})
export class WatchlistComponent {
  protected readonly authStore = inject(AuthStore);
}
