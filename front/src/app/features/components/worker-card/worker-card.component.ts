import {ChangeDetectionStrategy, Component, Input, OnDestroy, OnInit} from '@angular/core';
import {Router} from '@angular/router';
import {CommonModule} from '@angular/common';
import {IonBadge, IonCard, IonCardContent, IonIcon, IonRippleEffect} from '@ionic/angular';
import {WorkerService} from '../../services/worker.service';
import {WorkerMinimalProfile} from "../../models/user.model";
import {addIcons} from "ionicons";
import {arrowUpCircleOutline, heart, personCircleOutline, shieldCheckmark} from "ionicons/icons";
import {timeAgo} from "../../utils/time-ago";
import {LanguageManagerService} from "../../services/language-manager.service";
import {AuthService} from "../../services/auth.service";
import {ClientAccountService} from "../../services/client-account.service";
import {Observable, of} from "rxjs";

@Component({
    selector: 'worker-card',
    templateUrl: './worker-card.component.html',
    styleUrls: ['./worker-card.component.scss'],
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [CommonModule, IonRippleEffect, IonCard, IonIcon, IonBadge, IonCardContent]
})
export class WorkerCardComponent implements OnInit, OnDestroy {

  @Input() worker!: WorkerMinimalProfile;

  /** Heart shown on the photo when the visitor (CLIENT) has this profile in favorites. */
  isFavorite$: Observable<boolean> = of(false);

  private hoverDelayId: ReturnType<typeof setTimeout> | null = null;

  constructor(
    private workerService: WorkerService,
    private router: Router,
    protected languageService : LanguageManagerService,
    private authService: AuthService,
    private clientAccountService: ClientAccountService,
  ) {
    addIcons({
      heart, personCircleOutline, shieldCheckmark, arrowUpCircleOutline
    });
  }

  ngOnInit(): void {
    if (this.authService.getUser()?.role === 'CLIENT') {
      this.clientAccountService.ensureLoaded();
      this.isFavorite$ = this.clientAccountService.isFavorite$(this.worker.id);
    }
  }

  // ── Hover ────────────────────────────────________________──────────────────

  onMouseEnter(): void {
    // Prefetch in the background when the card is hovered
    this.hoverDelayId = setTimeout(() => {
      this.workerService.prefetchProfile(this.worker.id);
    }, 300);
  }

  onMouseLeave(): void {
    if (this.hoverDelayId) clearTimeout(this.hoverDelayId);
  }

  // ── Navigation ─────────────────────────────────────────────────────────────

  navigateToProfile(): void {
    this.router.navigate(['/profile'], {
      queryParams: { id: this.worker.id },
      state: { from: this.router.url }
    });
  }

  /** "3 hours ago" (site language), empty when never refreshed. */
  refreshedAgo(): string {
    return timeAgo(this.worker.lastRefreshed, this.languageService.currentCode);
  }

  // ── Display URL ────────────────────────────────____________________________

  get displayUrl(): string | null {
    return this.worker.mainThumbUrl || null;
  }

  ngOnDestroy(): void {
    if (this.hoverDelayId) clearTimeout(this.hoverDelayId);
  }
}
