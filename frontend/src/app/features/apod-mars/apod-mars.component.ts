import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { ApodDto, MarsGalleryDto, TelemetryEnvelope } from '../../core/models/telemetry.models';
import { extractHttpErrorDetails } from '../../core/telemetry/retry-format.util';

@Component({
  selector: 'app-apod-mars',
  imports: [FormsModule],
  templateUrl: './apod-mars.component.html',
  styleUrl: './apod-mars.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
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
}
