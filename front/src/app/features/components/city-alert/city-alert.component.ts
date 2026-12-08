import {ChangeDetectionStrategy, Component, Input, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {notificationsOutline} from 'ionicons/icons';
import {ZoneSelectorComponent} from '../zone-selector/zone-selector.component';
import {GeographicZone} from '../../models/filter.model';
import {CityAlert, ClientAccountService} from '../../services/client-account.service';
import {LanguageManagerService} from '../../services/language-manager.service';

/**
 * Visitor's city alert (account tab): an email when a profile arrives in the chosen city, or anywhere in the
 * chosen region. Saved as soon as a zone is picked, like the other fields of the site.
 */
@Component({
  selector: 'app-city-alert',
  templateUrl: './city-alert.component.html',
  styleUrls: ['./city-alert.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, IonButton, IonIcon, IonSpinner, ZoneSelectorComponent]
})
export class CityAlertComponent implements OnInit {
  @Input() zones: GeographicZone[] = [];

  alert: CityAlert | null = null;
  parentId: number | undefined;
  childId: number | undefined;
  saving = false;
  message: { ok: boolean; key: string } | null = null;

  constructor(private clientAccountService: ClientAccountService, protected languageService: LanguageManagerService) {
    addIcons({ notificationsOutline });
  }

  async ngOnInit(): Promise<void> {
    try {
      this.show(await this.clientAccountService.getCityAlert());
    } catch (err) {
      console.warn('Could not load the city alert', err);
    }
  }

  /**
   * The selector gives a region, and maybe one of its cities (-1: "the whole region"): the city if any, else the
   * whole region; no region ("no alert") stops it.
   */
  async onZoneSelected(event: { parentZoneId: number | undefined; childZoneId: number | undefined }): Promise<void> {
    const target = event.childZoneId && event.childZoneId > 0 ? event.childZoneId : (event.parentZoneId ?? null);
    if (target === (this.alert?.zone?.id ?? null)) return;
    await this.save(target);
  }

  async stop(): Promise<void> {
    await this.save(null);
  }

  private async save(zoneId: number | null): Promise<void> {
    this.saving = true;
    this.message = null;
    try {
      this.show(await this.clientAccountService.setCityAlert(zoneId));
      this.message = { ok: true, key: zoneId === null ? 'city_alert_stopped' : 'city_alert_saved' };
    } catch (err) {
      console.error('Could not save the city alert', err);
      this.message = { ok: false, key: 'generic_error' };
    } finally {
      this.saving = false;
    }
  }

  private show(alert: CityAlert): void {
    this.alert = alert;
    const zone = alert.zone;
    if (!zone) {
      this.parentId = undefined;
      this.childId = undefined;
    } else if (zone.parentId) {
      this.parentId = zone.parentId;
      this.childId = zone.id;
    } else {
      this.parentId = zone.id;
      this.childId = -1; // "the whole region"
    }
  }
}
