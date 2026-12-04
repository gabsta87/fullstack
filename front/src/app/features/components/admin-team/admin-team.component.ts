import {ChangeDetectionStrategy, Component, OnDestroy, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {isPseudonym} from '../../utils/pseudonym';
import {IonButton, IonIcon} from '@ionic/angular';
import {RouterLink} from '@angular/router';
import {addIcons} from 'ionicons';
import {banOutline, lockClosedOutline, lockOpenOutline, mailOutline, trashOutline} from 'ionicons/icons';
import {InputTextModule} from 'primeng/inputtext';
import {firstValueFrom, Subscription} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {AuthService} from '../../services/auth.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {TeamAdmin} from '../../models/user.model';
import {ADMIN_RIGHTS, AdminRight, UserRole} from '../../models/roles';
import {canEditRights, canManageAccount} from '../../utils/admin-rights';

/** Mirror of InputLimits.EMAIL_MAX (backend). */
const EMAIL_MAX = 254;

/**
 * The admin team (Administration tab): every admin sees it with the rights of each one. Staff managers
 * (STAFF right) invite admins with their rights, change rights, lock (temporary), ban (left the team) or delete
 * admin accounts; nobody
 * changes a super admin nor their own rights. The backend checks all of it.
 */
@Component({
  selector: 'admin-team',
  imports: [CommonModule, FormsModule, IonButton, IonIcon, InputTextModule, RouterLink],
  templateUrl: './admin-team.component.html',
  styleUrls: ['./admin-team.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminTeamComponent implements OnInit, OnDestroy {

  readonly rights = ADMIN_RIGHTS;
  readonly emailMax = EMAIL_MAX;
  readonly superAdminRole = UserRole.SUPER_ADMIN;

  admins: TeamAdmin[] | null = null;
  /** Id of the admin whose change is being saved. */
  busyId: string | null = null;
  message: { key: string; ok: boolean } | null = null;

  inviteEmail = '';
  inviteRights = new Set<AdminRight>([AdminRight.MODERATION]);
  inviting = false;
  /** Invite a super admin (offered to super admins only). */
  inviteSuper = false;
  inviteMessage: { key: string; ok: boolean } | null = null;

  private sub?: Subscription;

  constructor(private adminService: AdminService, private auth: AuthService,
              public languageService: LanguageManagerService) {
    addIcons({banOutline, lockClosedOutline, lockOpenOutline, mailOutline, trashOutline});
  }

  /** A private message to another admin (any admin may write, whatever their rights); never to oneself or a banned admin. */
  /** Same rule as the server: an invited admin keeps their address as name until they choose a pseudonym. */
  hasPseudonym(a: TeamAdmin): boolean {
    return isPseudonym(a.username);
  }

  canWriteTo(a: TeamAdmin): boolean {
    return a.id !== this.auth.getUser()?.id && !a.banned;
  }

  get canManageStaff(): boolean {
    return this.auth.hasRight(AdminRight.STAFF);
  }

  get isSuperAdmin(): boolean {
    return this.auth.getUser()?.role === UserRole.SUPER_ADMIN;
  }

  get myId(): string | undefined {
    return this.auth.getUser()?.id;
  }

  get inviteEmailValid(): boolean {
    const email = this.inviteEmail.trim();
    return email.length > 0 && email.length <= EMAIL_MAX && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email);
  }

  /** An admin needs at least one right (a super admin holds them all); the server refuses otherwise. */
  get inviteRightsValid(): boolean {
    return this.inviteSuper || this.inviteRights.size > 0;
  }

  canEdit(admin: TeamAdmin): boolean {
    return canEditRights(this.auth.getUser(), admin);
  }

  canManage(admin: TeamAdmin): boolean {
    return canManageAccount(this.auth.getUser(), admin);
  }

  has(admin: TeamAdmin, right: AdminRight): boolean {
    return admin.rights.includes(right);
  }

  async ngOnInit(): Promise<void> {
    this.sub = this.adminService.adminsChanged$.subscribe(() => void this.load());
    await this.load();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  async load(): Promise<void> {
    try {
      this.admins = await firstValueFrom(this.adminService.getAdmins());
    } catch (err) {
      console.warn('Could not load the admin team', err);
      this.message = { key: 'admin_request_error', ok: false };
    }
  }

  async toggleRight(admin: TeamAdmin, right: AdminRight): Promise<void> {
    if (!this.canEdit(admin) || this.busyId) return;
    const rights = this.has(admin, right) ? admin.rights.filter(r => r !== right) : [...admin.rights, right];
    this.busyId = admin.id;
    this.message = null;
    try {
      const saved = await firstValueFrom(this.adminService.updateAdminRights(admin.id, rights));
      admin.rights = saved.rights;
      this.message = { key: 'admin_rights_saved', ok: true };
    } catch (err) {
      console.warn('Could not change the rights', err);
      this.message = { key: (err as HttpErrorResponse)?.status === 403 ? 'admin_rights_forbidden' : 'admin_request_error', ok: false };
      await this.load();
    } finally {
      this.busyId = null;
    }
  }

  async setLocked(admin: TeamAdmin, locked: boolean): Promise<void> {
    if (!this.canManage(admin) || this.busyId) return;
    await this.run(admin, () => firstValueFrom(this.adminService.updateWorkerStatus(admin.id, { locked })));
  }

  /** Ban: the admin left (resigned, dismissed). Lifted only by this explicit action, never by a new password. */
  async setBanned(admin: TeamAdmin, banned: boolean): Promise<void> {
    if (!this.canManage(admin) || this.busyId) return;
    const key = banned ? 'admin_team_ban_confirm' : 'admin_team_unban_confirm';
    if (!confirm(this.languageService.msg(key, { email: admin.email }))) return;
    await this.run(admin, () => firstValueFrom(this.adminService.updateWorkerStatus(admin.id, { banned })));
  }

  async remove(admin: TeamAdmin): Promise<void> {
    if (!this.canManage(admin) || this.busyId) return;
    if (!confirm(this.languageService.msg('admin_team_delete_confirm', { email: admin.email }))) return;
    await this.run(admin, () => firstValueFrom(this.adminService.deleteUser(admin.id)));
  }

  toggleInviteRight(right: AdminRight): void {
    if (this.inviteRights.has(right)) this.inviteRights.delete(right); else this.inviteRights.add(right);
    this.inviteMessage = null;
  }

  async invite(): Promise<void> {
    if (!this.canManageStaff || this.inviting || !this.inviteEmailValid || !this.inviteRightsValid) return;
    this.inviting = true;
    this.inviteMessage = null;
    try {
      const asSuper = this.inviteSuper && this.isSuperAdmin;
      await firstValueFrom(this.adminService.inviteAdmin(this.inviteEmail.trim(),
        ADMIN_RIGHTS.filter(r => asSuper || this.inviteRights.has(r)), asSuper));
      this.inviteEmail = '';
      this.inviteSuper = false;
      this.inviteRights = new Set<AdminRight>([AdminRight.MODERATION]);
      this.inviteMessage = { key: 'admin_invite_success', ok: true };
    } catch (err) {
      const status = (err as HttpErrorResponse)?.status;
      this.inviteMessage = { key: status === 409 ? 'email_taken' : 'admin_invite_error', ok: false };
    } finally {
      this.inviting = false;
    }
  }

  private async run(admin: TeamAdmin, action: () => Promise<unknown>): Promise<void> {
    this.busyId = admin.id;
    this.message = null;
    try {
      await action();
      await this.load();
    } catch (err) {
      console.warn('Admin account action failed', err);
      this.message = { key: (err as HttpErrorResponse)?.status === 403 ? 'admin_rights_forbidden' : 'admin_request_error', ok: false };
    } finally {
      this.busyId = null;
    }
  }
}
