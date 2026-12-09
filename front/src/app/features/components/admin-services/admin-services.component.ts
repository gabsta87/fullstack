import {ChangeDetectionStrategy, Component, ElementRef} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton, IonIcon} from '@ionic/angular';
import {InputTextModule} from 'primeng/inputtext';
import {TableModule} from 'primeng/table';
import {addIcons} from 'ionicons';
import {addOutline, searchOutline, trashOutline} from 'ionicons/icons';
import {combineLatest, firstValueFrom, map, Observable} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {Service} from '../../models/common.model';
import {searchServices} from '../../utils/admin-lists';
import {InlineEdit} from '../../utils/inline-edit';
import {InputLimits} from '../../utils/input-limits';
import {AdminDashboardContext} from '../admin-dashboard/admin-dashboard.context';

/** Services tab of the admin dashboard: the services advertisers offer, searched, added, renamed in place, deleted. */
@Component({
  selector: 'admin-services',
  templateUrl: './admin-services.component.html',
  styleUrls: ['./admin-services.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonButton, IonIcon, InputTextModule, TableModule]
})
export class AdminServicesComponent {
  readonly displayedServices$: Observable<Service[]>;
  readonly serviceNameMax = InputLimits.NAME_MAX;
  readonly serviceDescMax = InputLimits.DESCRIPTION_MAX;
  readonly edit = new InlineEdit<'service-name' | 'service-desc'>(() => this.host.nativeElement);

  constructor(protected ctx: AdminDashboardContext, private adminService: AdminService, private host: ElementRef<HTMLElement>,
              protected languageService: LanguageManagerService) {
    addIcons({ addOutline, searchOutline, trashOutline });
    this.displayedServices$ = combineLatest([this.adminService.services$, ctx.serviceSearch$]).pipe(
      map(([services, text]) => searchServices(services || [], text)));
  }

  setServiceSearch(text: string): void {
    this.ctx.serviceSearch$.next(text);
  }

  async openServiceModal() {
    const name = prompt(this.languageService.msg('admin_service_name_prompt'));
    if (!name || name.trim() === '') return;
    const description = prompt(this.languageService.msg('admin_service_desc_prompt')) || undefined;
    try {
      await firstValueFrom(this.adminService.updateService({
        name: name.trim(),
        description: description ? description.trim() : undefined
      }));
    } catch (err: any) {
      alert(this.languageService.msg(err?.status === 409 ? 'admin_service_exists' : 'admin_service_create_error'));
    }
  }

  /** Called by Enter and by blur on the edited cell: only the first one saves. */
  async saveEdit(service: Service): Promise<void> {
    const done = this.edit.finish(service.id);
    if (!done) return;
    const { kind, value } = done;
    try {
      if (kind === 'service-name') {
        if (!value) { alert(this.languageService.msg('admin_service_name_empty')); return; }
        if (value === service.name) return;
        await firstValueFrom(this.adminService.updateService({ id: service.id, name: value, description: service.description ?? '' }));
      } else {
        if (value === (service.description ?? '')) return;
        await firstValueFrom(this.adminService.updateService({ id: service.id, name: service.name, description: value }));
      }
    } catch (err: any) {
      alert(this.languageService.msg(err?.status === 409 ? 'admin_service_exists' : 'admin_service_update_error'));
    }
  }

  async deleteService(id: number) {
    if (!confirm(this.languageService.msg('admin_service_delete_confirm'))) return;
    try {
      await firstValueFrom(this.adminService.deleteService(id));
    } catch {
      alert(this.languageService.msg('admin_service_delete_error'));
    }
  }
}
