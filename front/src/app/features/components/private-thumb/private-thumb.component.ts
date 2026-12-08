import {ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnChanges, OnDestroy} from '@angular/core';
import {AdminService} from '../../services/admin-service';

/** Small image that may be private (certification and age documents): downloaded with the admin token. */
@Component({
  selector: 'app-private-thumb',
  template: `@if (src) { <img [src]="src" [alt]="alt" draggable="false" /> } @else { <span class="placeholder"></span> }`,
  styles: [`
    :host { display: block; width: 100%; height: 100%; }
    img, .placeholder { display: block; width: 100%; height: 100%; object-fit: cover; border-radius: inherit; }
    .placeholder { background: rgba(0, 0, 0, 0.08); }
  `],
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class PrivateThumbComponent implements OnChanges, OnDestroy {
  @Input({required: true}) url!: string;
  @Input() alt = '';
  src = '';

  constructor(private adminService: AdminService, private cdr: ChangeDetectorRef) {}

  async ngOnChanges() {
    this.release();
    const url = this.url;
    try {
      const src = await this.adminService.loadCertificationPhoto(url);
      if (url !== this.url) {
        if (src.startsWith('blob:')) URL.revokeObjectURL(src);
        return;
      }
      this.src = src;
    } catch (err) {
      console.error('Could not load a thumbnail', err);
    }
    this.cdr.markForCheck();
  }

  private release() {
    if (this.src.startsWith('blob:')) URL.revokeObjectURL(this.src);
    this.src = '';
  }

  ngOnDestroy() {
    this.release();
  }
}
