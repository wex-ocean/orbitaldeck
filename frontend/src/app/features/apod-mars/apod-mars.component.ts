import { ChangeDetectionStrategy, Component } from '@angular/core';

@Component({
  selector: 'app-apod-mars',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="hud-panel feature-stage">
      <header class="stage-header">
        <div>
          <span class="telemetry-badge telemetry-badge--nasa">DEEP SPACE IMAGERY</span>
          <h1>Cosmic Imagery (APOD &amp; EPIC)</h1>
          <p>
            Browse NASA Astronomy Picture of the Day archives alongside active DSCOVR EPIC
            full-disc Earth imagery served via the Mars fallback gateway.
          </p>
        </div>
        <span class="telemetry-badge telemetry-badge--live">
          <span class="status-dot"></span>
          CHANNEL READY
        </span>
      </header>
      <div class="stage-grid">
        <div class="hud-panel hud-panel--elevated stage-card">
          <span class="mono-metric card-kicker">APOD ARCHIVE</span>
          <h3>GET /api/v1/apod</h3>
          <p>Supports single-date lookup or randomized multi-item exploration feeds.</p>
        </div>
        <div class="hud-panel hud-panel--elevated stage-card">
          <span class="mono-metric card-kicker">FALLBACK GATEWAY</span>
          <h3>GET /api/v1/mars/photos</h3>
          <p>Surfaces ARCHIVED_FALLBACK status and live NASA EPIC natural imagery frames.</p>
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
export class ApodMarsComponent {}
