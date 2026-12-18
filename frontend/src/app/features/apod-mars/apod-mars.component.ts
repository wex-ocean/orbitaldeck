import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import {
  ApodDto,
  EpicImageDto,
  MarsGalleryDto,
  TelemetryEnvelope,
} from '../../core/models/telemetry.models';
import {
  extractHttpErrorDetails,
  formatUtcTimestamp,
} from '../../core/telemetry/retry-format.util';

@Component({
  selector: 'app-apod-mars',
  imports: [FormsModule],
  templateUrl: './apod-mars.component.html',
  styleUrl: './apod-mars.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '(document:keydown.escape)': 'closePreview()',
  },
})
export class ApodMarsComponent {
  private readonly sanitizer = inject(DomSanitizer);

  protected readonly todayUtc = new Date().toISOString().slice(0, 10);
  protected readonly selectedDate = signal(this.todayUtc);
  protected readonly preferHd = signal(true);

  protected readonly apodResource = httpResource<TelemetryEnvelope<ApodDto[]>>(() => ({
    url: '/api/v1/apod',
    params: { date: this.selectedDate() },
  }));

  protected readonly marsResource = httpResource<TelemetryEnvelope<MarsGalleryDto>>(
    () => '/api/v1/mars/photos'
  );

  // Recent Cosmic Archive (/api/v1/apod?count=6), deferred while APOD quota is exhausted
  protected readonly archiveRequested = signal(false);
  protected readonly shouldFetchArchive = computed(
    () => this.archiveRequested() || this.apodResource.hasValue()
  );

  protected readonly archiveResource = httpResource<TelemetryEnvelope<ApodDto[]>>(() => {
    if (!this.shouldFetchArchive()) {
      return undefined;
    }
    return {
      url: '/api/v1/apod',
      params: { count: 6 },
    };
  });

  protected readonly apodItem = computed(() =>
    this.apodResource.hasValue() ? (this.apodResource.value()?.data[0] ?? null) : null
  );

  protected readonly apodError = computed(() => {
    const err = this.apodResource.error();
    return err ? extractHttpErrorDetails(err) : null;
  });

  protected readonly displayImageUrl = computed(() => {
    const item = this.apodItem();
    if (!item) {
      return null;
    }
    return this.preferHd() && item.hdUrl ? item.hdUrl : item.url;
  });

  protected readonly safeVideoUrl = computed<SafeResourceUrl | null>(() => {
    const item = this.apodItem();
    if (!item || item.mediaType !== 'video' || !item.url.startsWith('https://')) {
      return null;
    }
    return this.sanitizer.bypassSecurityTrustResourceUrl(item.url);
  });

  protected readonly marsGallery = computed(() =>
    this.marsResource.hasValue() ? (this.marsResource.value()?.data ?? null) : null
  );

  protected readonly marsError = computed(() => {
    const err = this.marsResource.error();
    return err ? extractHttpErrorDetails(err) : null;
  });

  // Interactive DSCOVR/EPIC 24h Rotation Player State
  protected readonly epicFrames = computed<EpicImageDto[]>(
    () => this.marsGallery()?.epicImages ?? []
  );

  protected readonly activeEpicIndex = linkedSignal<number, number>({
    source: () => this.epicFrames().length,
    computation: () => 0,
  });

  protected readonly isPlayingEpic = signal(false);

  protected readonly activeEpicFrame = computed<EpicImageDto | null>(() => {
    const frames = this.epicFrames();
    if (frames.length === 0) {
      return null;
    }
    const idx = Math.min(Math.max(0, this.activeEpicIndex()), frames.length - 1);
    return frames[idx];
  });

  protected readonly archiveItems = computed<ApodDto[]>(() =>
    this.archiveResource.hasValue() ? (this.archiveResource.value()?.data ?? []).slice(0, 6) : []
  );

  protected readonly archiveError = computed(() => {
    const err = this.archiveResource.error();
    return err ? extractHttpErrorDetails(err) : null;
  });

  protected readonly previewApod = signal<ApodDto | null>(null);

  protected readonly previewSafeVideoUrl = computed<SafeResourceUrl | null>(() => {
    const item = this.previewApod();
    if (!item || item.mediaType !== 'video' || !item.url.startsWith('https://')) {
      return null;
    }
    return this.sanitizer.bypassSecurityTrustResourceUrl(item.url);
  });

  constructor() {
    effect((onCleanup) => {
      const playing = this.isPlayingEpic();
      const count = this.epicFrames().length;
      if (!playing || count <= 1 || typeof window === 'undefined') {
        return;
      }
      const timerId = window.setInterval(() => {
        this.activeEpicIndex.update((idx) => (idx + 1) % count);
      }, 600);
      onCleanup(() => window.clearInterval(timerId));
    });

    effect(() => {
      const frames = this.epicFrames();
      if (typeof Image === 'undefined') {
        return;
      }
      for (const frame of frames) {
        if (frame.imageUrl) {
          const preloaded = new Image();
          preloaded.src = frame.imageUrl;
        }
      }
    });
  }

  protected toggleEpicPlayback(): void {
    if (this.epicFrames().length <= 1) {
      return;
    }
    this.isPlayingEpic.update((playing) => !playing);
  }

  protected stepEpicFrame(delta: number): void {
    const count = this.epicFrames().length;
    if (count === 0) {
      return;
    }
    this.isPlayingEpic.set(false);
    this.activeEpicIndex.update((idx) => (idx + delta + count) % count);
  }

  protected selectEpicFrame(index: number): void {
    const count = this.epicFrames().length;
    if (count === 0) {
      return;
    }
    this.isPlayingEpic.set(false);
    this.activeEpicIndex.set(Math.min(Math.max(0, index), count - 1));
  }

  protected onScrubEpic(event: Event): void {
    const input = event.target as HTMLInputElement | null;
    if (!input) {
      return;
    }
    this.selectEpicFrame(Number(input.value));
  }

  protected formatEpicTime(dateStr: string | null | undefined): string {
    return formatUtcTimestamp(dateStr);
  }

  protected formatEpicClockOnly(dateStr: string | null | undefined): string {
    const formatted = formatUtcTimestamp(dateStr);
    const match = /\d{2}:\d{2}/.exec(formatted);
    return match ? match[0] : formatted;
  }

  protected loadArchive(): void {
    if (this.shouldFetchArchive()) {
      this.archiveResource.reload();
    } else {
      this.archiveRequested.set(true);
    }
  }

  protected openPreview(item: ApodDto): void {
    this.previewApod.set(item);
  }

  protected closePreview(): void {
    this.previewApod.set(null);
  }
}
