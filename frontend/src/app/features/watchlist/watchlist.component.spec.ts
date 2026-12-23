import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { WatchlistAlertsStore } from '../../core/telemetry/watchlist-alerts.store';
import { WatchlistComponent } from './watchlist.component';

describe('WatchlistComponent', () => {
  let fixture: ComponentFixture<WatchlistComponent>;
  let httpMock: HttpTestingController;
  let alertsStore: WatchlistAlertsStore;

  const sampleAsteroid = {
    id: 'ast-1',
    neoReferenceId: '3542519',
    asteroidName: '(2010 PK9)',
    alertThresholdLunarDist: 5,
    notifyOnHazardous: true,
    createdAt: '2026-12-20T00:00:00Z',
  };

  const sampleAlert = {
    id: 'alert-1',
    alertType: 'ASTEROID_PROXIMITY' as const,
    severity: 'WARNING' as const,
    sourceRefId: '3542519',
    title: 'Close approach: (2010 PK9)',
    message: 'Passes Earth at 4.25 LD.',
    observedValue: '4.25 LD',
    thresholdValue: '5.00 LD',
    acknowledged: false,
    createdAt: '2026-12-21T12:00:00Z',
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [WatchlistComponent],
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    alertsStore = TestBed.inject(WatchlistAlertsStore);
    fixture = TestBed.createComponent(WatchlistComponent);

    httpMock.expectOne('/api/v1/watchlist/asteroids').flush([sampleAsteroid]);
    httpMock.expectOne('/api/v1/watchlist/events').flush([]);
    httpMock.expectOne('/api/v1/watchlist/alerts?unacknowledgedOnly=false').flush({
      alerts: [sampleAlert],
      unacknowledgedCount: 1,
    });
    await fixture.whenStable();
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('loads alerts inbox and syncs unread count in WatchlistAlertsStore', () => {
    expect(alertsStore.unacknowledgedCount()).toBe(1);
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Close approach: (2010 PK9)');
    expect(el.textContent).toContain('1 unread');
  });

  it('rejects non-positive threshold edits locally and sends PATCH when valid', async () => {
    const component = fixture.componentInstance as unknown as {
      startEditAsteroid: (item: typeof sampleAsteroid) => void;
      onEditThresholdChange: (val: number) => void;
      editNotifyHazardous: { set: (val: boolean) => void };
      saveAsteroidEdit: (item: typeof sampleAsteroid) => void;
    };

    component.startEditAsteroid(sampleAsteroid);
    component.onEditThresholdChange(0);
    component.saveAsteroidEdit(sampleAsteroid);
    await fixture.whenStable();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'Alert threshold must be greater than 0 LD.'
    );
    httpMock.expectNone('/api/v1/watchlist/asteroids/ast-1');

    component.onEditThresholdChange(2.75);
    component.editNotifyHazardous.set(false);
    component.saveAsteroidEdit(sampleAsteroid);

    const patchReq = httpMock.expectOne('/api/v1/watchlist/asteroids/ast-1');
    expect(patchReq.request.method).toBe('PATCH');
    expect(patchReq.request.body).toEqual({
      alertThresholdLunarDist: 2.75,
      notifyOnHazardous: false,
    });
    patchReq.flush({
      ...sampleAsteroid,
      alertThresholdLunarDist: 2.75,
      notifyOnHazardous: false,
    });
    await fixture.whenStable();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('2.75 LD');
  });

  it('filters unacknowledged alerts and decrements unread count on acknowledge', async () => {
    const component = fixture.componentInstance as unknown as {
      toggleUnacknowledgedOnly: (checked: boolean) => void;
      acknowledgeAlert: (alert: typeof sampleAlert) => void;
    };

    component.toggleUnacknowledgedOnly(true);
    const filterReq = httpMock.expectOne('/api/v1/watchlist/alerts?unacknowledgedOnly=true');
    filterReq.flush({
      alerts: [sampleAlert],
      unacknowledgedCount: 1,
    });
    await fixture.whenStable();

    component.acknowledgeAlert(sampleAlert);
    const ackReq = httpMock.expectOne('/api/v1/watchlist/alerts/alert-1/acknowledge');
    expect(ackReq.request.method).toBe('PATCH');
    ackReq.flush({ ...sampleAlert, acknowledged: true });
    await fixture.whenStable();

    expect(alertsStore.unacknowledgedCount()).toBe(0);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'No unacknowledged alerts right now.'
    );
  });
});
