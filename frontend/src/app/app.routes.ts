import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    redirectTo: 'asteroids',
  },
  {
    path: 'asteroids',
    title: 'OrbitalDeck — Asteroids (NeoWs)',
    loadComponent: () =>
      import('./features/asteroids/asteroids.component').then((m) => m.AsteroidsComponent),
  },
  {
    path: 'space-weather',
    title: 'OrbitalDeck — Space Weather (DONKI)',
    loadComponent: () =>
      import('./features/space-weather/space-weather.component').then(
        (m) => m.SpaceWeatherComponent
      ),
  },
  {
    path: 'earth-events',
    title: 'OrbitalDeck — Earth Hazards (EONET)',
    loadComponent: () =>
      import('./features/earth-events/earth-events.component').then(
        (m) => m.EarthEventsComponent
      ),
  },
  {
    path: 'apod-mars',
    title: 'OrbitalDeck — Cosmic Imagery (APOD & EPIC)',
    loadComponent: () =>
      import('./features/apod-mars/apod-mars.component').then((m) => m.ApodMarsComponent),
  },
  {
    path: 'watchlist',
    title: 'OrbitalDeck — Watchlist & Alerts',
    canActivate: [authGuard],
    loadComponent: () =>
      import('./features/watchlist/watchlist.component').then((m) => m.WatchlistComponent),
  },
  {
    path: '**',
    redirectTo: 'asteroids',
  },
];
