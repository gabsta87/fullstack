import {ChangeDetectionStrategy, ChangeDetectorRef, Component, ElementRef, EventEmitter, Input, NgZone, OnChanges, OnDestroy, OnInit, Output} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonIcon} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {chevronBackOutline, chevronForwardOutline, closeOutline, contrastOutline, refreshOutline, sunnyOutline} from 'ionicons/icons';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {ImageAdjust, imageStyle, NEUTRAL_ADJUST, panBy, zoomBy} from '../../utils/age-review';

/**
 * Full-size view of images for the admins (certifications): previous / next, zoom with the wheel or the buttons,
 * move the zoomed image by dragging it, rotation, brightness and contrast. Private images (certification and age
 * documents) are downloaded with the admin token.
 */
@Component({
  selector: 'app-image-viewer',
  templateUrl: './image-viewer.component.html',
  styleUrls: ['./image-viewer.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, FormsModule, IonIcon]
})
export class ImageViewerComponent implements OnInit, OnChanges, OnDestroy {
  /** URLs to show (public or private API paths); null closes the viewer. */
  @Input() urls: string[] | null = null;
  @Input() index = 0;
  /** Optional caption of each image (same order as urls). */
  @Input() captions: string[] = [];
  @Output() closed = new EventEmitter<void>();

  sources: string[] = [];
  adjust: ImageAdjust = {...NEUTRAL_ADJUST};
  private drag: { x: number; y: number; moved: boolean } | null = null;
  private loaded: string[] = [];

  // Captured on the window: Escape closes the viewer only, not the modal under it
  private readonly keyListener = (event: KeyboardEvent) => this.zone.run(() => this.onKey(event));

  constructor(private adminService: AdminService, private cdr: ChangeDetectorRef, private zone: NgZone,
              private host: ElementRef<HTMLElement>, protected languageService: LanguageManagerService) {
    addIcons({chevronBackOutline, chevronForwardOutline, closeOutline, contrastOutline, refreshOutline, sunnyOutline});
    window.addEventListener('keydown', this.keyListener, true);
  }

  ngOnInit() {
    // Moved to the page body once Angular has inserted it: a fixed overlay inside a page or a modal stays under its header
    document.body.appendChild(this.host.nativeElement);
  }

  async ngOnChanges() {
    this.release();
    this.adjust = {...NEUTRAL_ADJUST};
    if (!this.urls?.length) {
      this.sources = [];
      return;
    }
    const urls = this.urls;
    this.sources = urls.map(() => '');
    await Promise.all(urls.map(async (url, i) => {
      try {
        const src = await this.adminService.loadCertificationPhoto(url);
        if (src.startsWith('blob:')) this.loaded.push(src);
        if (this.urls === urls) this.sources[i] = src;
      } catch (err) {
        console.error('Could not load an image', err);
      }
    }));
    this.cdr.markForCheck();
  }

  get style() {
    return imageStyle(this.adjust);
  }

  go(step: number) {
    const n = this.sources.length;
    if (n < 2) return;
    this.index = (this.index + step + n) % n;
    this.adjust = {...NEUTRAL_ADJUST};
  }

  zoom(step: number) {
    this.adjust = zoomBy(this.adjust, step);
  }

  rotate() {
    this.adjust = {...this.adjust, rotation: (this.adjust.rotation + 90) % 360};
  }

  reset() {
    this.adjust = {...NEUTRAL_ADJUST};
  }

  onWheel(event: WheelEvent) {
    event.preventDefault();
    this.zoom(event.deltaY < 0 ? 0.25 : -0.25);
  }

  onPointerDown(event: PointerEvent) {
    if (this.adjust.zoom <= 1) return;
    (event.target as Element).setPointerCapture?.(event.pointerId);
    this.drag = {x: event.clientX, y: event.clientY, moved: false};
  }

  onPointerMove(event: PointerEvent, frame: HTMLElement) {
    if (!this.drag) return;
    const dx = event.clientX - this.drag.x;
    const dy = event.clientY - this.drag.y;
    this.drag = {x: event.clientX, y: event.clientY, moved: true};
    this.adjust = panBy(this.adjust, dx, dy, frame.clientWidth, frame.clientHeight);
  }

  onPointerUp() {
    this.drag = null;
  }

  close() {
    this.closed.emit();
  }

  onKey(event: KeyboardEvent) {
    if (!this.urls?.length) return;
    if (event.key === 'Escape') { event.stopImmediatePropagation(); event.preventDefault(); this.close(); }
    else if (event.key === 'ArrowLeft') this.go(-1);
    else if (event.key === 'ArrowRight') this.go(1);
    else if (event.key === '+' || event.key === '=') this.zoom(0.5);
    else if (event.key === '-') this.zoom(-0.5);
    else return;
    this.cdr.markForCheck();
  }

  private release() {
    this.loaded.forEach(u => URL.revokeObjectURL(u));
    this.loaded = [];
  }

  ngOnDestroy() {
    window.removeEventListener('keydown', this.keyListener, true);
    this.host.nativeElement.remove();
    this.release();
  }
}
