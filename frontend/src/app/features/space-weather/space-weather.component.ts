import { ChangeDetectionStrategy, Component } from '@angular/core';

@Component({
  selector: 'app-space-weather',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="hud-panel feature-stage">
      <header class="stage-header">
        <div>
          <span class="telemetry-badge telemetry-badge--violet">DONKI HELIOPHYSICS</span>
          <h1>Space Weather Command</h1>
          <p>
            Concurrent virtual-thread telemetry across Solar Flares (FLR), Coronal Mass Ejections
            (CME), and Geomagnetic Storms (GST).
          </p>
        </div>
        <span class="telemetry-badge telemetry-badge--live">
          <span class="status-dot"></span>
          CHANNEL READY
        </span>
      </header>
      <div class="hud-panel hud-panel--elevated stage-card">
        <span class="mono-metric card-kicker">ENDPOINT</span>
        <h3>GET /api/v1/space-weather</h3>
        <p>Normalizes multi-stream DONKI events with peak timestamps, Kp indices, and linked IDs.</p>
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
export class SpaceWeatherComponent {}
