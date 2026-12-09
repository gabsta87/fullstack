import {ChangeDetectionStrategy, Component, ElementRef} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton, IonIcon} from '@ionic/angular';
import {InputTextModule} from 'primeng/inputtext';
import {TableModule} from 'primeng/table';
import {addIcons} from 'ionicons';
import {addOutline, chevronDownOutline, chevronForwardOutline, searchOutline, trashOutline} from 'ionicons/icons';
import {combineLatest, firstValueFrom, map, Observable} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {GeographicZoneWithParent} from '../../models/filter.model';
import {searchZones, ZoneRow} from '../../utils/admin-lists';
import {InlineEdit} from '../../utils/inline-edit';
import {InputLimits} from '../../utils/input-limits';
import {AdminDashboardContext} from '../admin-dashboard/admin-dashboard.context';

/** Zones tab of the admin dashboard: regions and their cities, searched, added, renamed in place, deleted. */
@Component({
  selector: 'admin-zones',
  templateUrl: './admin-zones.component.html',
  styleUrls: ['./admin-zones.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonButton, IonIcon, InputTextModule, TableModule]
})
export class AdminZonesComponent {
  /** Regions (collapsed unless unfolded, or matching the search) with their cities under them, by name. */
  readonly visibleZones$: Observable<ZoneRow[]>;
  readonly zoneNameMax = InputLimits.NAME_MAX;
  readonly edit = new InlineEdit<'zone'>(() => this.host.nativeElement);

  constructor(protected ctx: AdminDashboardContext, private adminService: AdminService, private host: ElementRef<HTMLElement>,
              protected languageService: LanguageManagerService) {
    addIcons({ addOutline, chevronDownOutline, chevronForwardOutline, searchOutline, trashOutline });
    const rows$ = this.adminService.zones$.pipe(map(zoneRows));
    this.visibleZones$ = combineLatest([rows$, ctx.expandedZones$, ctx.zoneSearch$]).pipe(
      map(([zones, expanded, text]) => searchZones(zones, expanded, text)));
  }

  setZoneSearch(text: string): void {
    this.ctx.zoneSearch$.next(text);
  }

  toggleZone(id: number) {
    const expanded = this.ctx.expandedZones$.value;
    if (expanded.has(id)) expanded.delete(id); else expanded.add(id);
    this.ctx.expandedZones$.next(expanded);
  }

  async openZoneModal(parentId: number | null = null) {
    const name = prompt(this.languageService.msg(parentId ? 'admin_zone_child_prompt' : 'admin_zone_parent_prompt'));
    if (!name || name.trim() === '') return;
    if (parentId !== null && !this.ctx.expandedZones$.value.has(parentId)) this.toggleZone(parentId); // show the new child
    try {
      await firstValueFrom(this.adminService.updateRegion({ name: name.trim(), ...(parentId !== null ? { parentId } : {}) }));
    } catch (err: any) {
      alert(this.languageService.msg(err?.status === 409 ? 'admin_zone_exists' : 'admin_zone_create_error'));
    }
  }

  /** Called by Enter and by blur on the edited cell: only the first one saves. */
  async saveEdit(zone: ZoneRow): Promise<void> {
    const done = this.edit.finish(zone.id);
    if (!done || !done.value || done.value === zone.name) return;
    try {
      await firstValueFrom(this.adminService.updateRegion({ id: zone.id, name: done.value, parentId: zone.parentId }));
    } catch (err: any) {
      alert(this.languageService.msg(err?.status === 409 ? 'admin_zone_exists' : 'admin_zone_update_error'));
    }
  }

  async deleteZone(id: number) {
    if (!confirm(this.languageService.msg('admin_zone_delete_confirm'))) return;
    try {
      await firstValueFrom(this.adminService.deleteRegion(id));
    } catch (err: any) {
      alert(this.languageService.msg(err?.status === 409 ? 'admin_zone_in_use' : 'admin_zone_delete_error'));
    }
  }
}

/** Regions by name, each followed by its cities (by name). */
function zoneRows(zones: GeographicZoneWithParent[] | null): ZoneRow[] {
  if (!zones) return [];
  const byName = (a: { name: string }, b: { name: string }) => a.name.localeCompare(b.name);
  return zones.filter(z => !z.parentId).sort(byName).flatMap(parent => {
    const children = zones.filter(z => z.parentId === parent.id).sort(byName);
    return [
      { id: parent.id, name: parent.name, level: 0, parentId: parent.parentId ?? null, childCount: children.length },
      ...children.map(child => ({ id: child.id, name: child.name, level: 1, parentId: parent.id, childCount: 0 })),
    ];
  });
}
