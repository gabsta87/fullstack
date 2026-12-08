import {ChangeDetectionStrategy, Component, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {createOutline, documentTextOutline, gridOutline, timeOutline} from 'ionicons/icons';
import {AdminLegalService} from '../../services/admin-legal.service';
import {AuthService} from '../../services/auth.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminLegalText} from '../../models/admin-legal.model';
import {AdminRight} from '../../models/roles';
import {InputLimits} from '../../utils/input-limits';
import {byKeyAndLanguage, draftProblem, legalKeys} from '../../utils/legal-texts';

/**
 * Legal texts tab: the current text of each language, its history (who published each version, when, and whether
 * it was a correction), and all the languages side by side. Every admin reads; admins with the LEGAL right (super
 * admins included) publish a new version, the earlier ones stay (proof of what was accepted).
 */
@Component({
  selector: 'admin-legal',
  imports: [CommonModule, FormsModule, IonButton, IonIcon, IonSpinner],
  templateUrl: './admin-legal.component.html',
  styleUrls: ['./admin-legal.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminLegalComponent implements OnInit {

  readonly maxLength = InputLimits.LEGAL_CONTENT_MAX;

  /** null while loading. */
  texts: AdminLegalText[] | null = null;
  table: Record<string, Record<string, AdminLegalText>> = {};
  keys: string[] = [];
  loadError = false;

  key = '';
  /** Site language code, lower case. */
  language = 'fr';
  view: 'one' | 'all' = 'one';

  history: AdminLegalText[] | null = null;
  /** The version read in the left panel (an older one from the history), null: the current one. */
  viewed: AdminLegalText | null = null;

  editing = false;
  draft = '';
  minorChange = false;
  publishing = false;
  /** Key of admin.legal shown after a publication or a refusal. */
  message: { key: string; ok: boolean; params?: Record<string, string | number> } | null = null;

  constructor(private legalService: AdminLegalService, private auth: AuthService,
              public languageService: LanguageManagerService) {
    addIcons({createOutline, documentTextOutline, gridOutline, timeOutline});
  }

  ngOnInit(): void {
    this.load();
  }

  /** LEGAL right (super admins hold every right); the backend refuses the others anyway. */
  get canPublish(): boolean {
    return this.auth.hasRight(AdminRight.LEGAL);
  }

  /** The 9 site languages, lower case codes (as stored with the texts). */
  get languages(): { code: string; label: string; flag: string }[] {
    return this.languageService.availableLanguages.map(l => ({...l, code: l.code.toLowerCase()}));
  }

  get current(): AdminLegalText | null {
    return this.table[this.key]?.[this.language] ?? null;
  }

  /** The text in the left panel: an older version picked in the history, or the current one. */
  get shown(): AdminLegalText | null {
    return this.viewed ?? this.current;
  }

  get problem(): string | null {
    return draftProblem(this.draft, this.current?.content ?? null);
  }

  load(): void {
    this.legalService.current().subscribe({
      next: texts => {
        this.texts = texts;
        this.table = byKeyAndLanguage(texts);
        this.keys = legalKeys(texts);
        if (!this.keys.includes(this.key)) this.key = this.keys[0] ?? '';
        this.loadHistory();
      },
      error: err => {
        console.error('Could not load the legal texts', err);
        this.loadError = true;
        this.texts = [];
      },
    });
  }

  selectKey(key: string): void {
    if (key === this.key || !this.confirmLeave()) return;
    this.key = key;
    this.reset();
  }

  selectLanguage(code: string): void {
    if (code === this.language || !this.confirmLeave()) return;
    this.language = code;
    this.view = 'one';
    this.reset();
  }

  /** Reads an older version (click again or "back" for the current one). */
  showVersion(version: AdminLegalText): void {
    this.viewed = version.version === this.current?.version ? null : version;
  }

  startEditing(from?: AdminLegalText): void {
    this.draft = (from ?? this.current)?.content ?? '';
    this.minorChange = false;
    this.message = null;
    this.editing = true;
    this.viewed = null;
  }

  cancelEditing(): void {
    if (!this.confirmLeave()) return;
    this.editing = false;
    this.draft = '';
  }

  publish(): void {
    if (this.publishing || this.problem) return;
    const language = this.languageService.getLanguageMeta(this.language.toUpperCase()).label;
    const confirmKey = this.minorChange ? 'admin_legal_confirm_minor'
      : this.key === 'WORKER_TERMS' ? 'admin_legal_confirm_terms'
      : this.key === 'ADULT_NOTICE' ? 'admin_legal_confirm_notice' : 'admin_legal_confirm';
    if (!confirm(this.languageService.msg(confirmKey, {language}))) return;

    this.publishing = true;
    this.legalService.publish(this.key, this.language, this.draft, this.minorChange && !!this.current).subscribe({
      next: res => {
        this.publishing = false;
        this.editing = false;
        this.draft = '';
        this.message = {key: 'published', ok: true, params: {version: res.version}};
        this.load();
      },
      error: (err: HttpErrorResponse) => {
        this.publishing = false;
        this.message = {key: err.status === 403 ? 'error_right' : err.status === 400 ? 'error_invalid' : 'error', ok: false};
      },
    });
  }

  /** Text direction of a language (Arabic reads right to left). */
  dir(code: string): 'rtl' | 'ltr' {
    return code === 'ar' ? 'rtl' : 'ltr';
  }

  /** Name of a text in the tab (its key for a text without a translation of its name). */
  keyLabel(t: any, key: string): string {
    return t.admin?.legal?.['key_' + key] ?? key;
  }

  private reset(): void {
    this.editing = false;
    this.draft = '';
    this.viewed = null;
    this.message = null;
    this.loadHistory();
  }

  private loadHistory(): void {
    this.history = null;
    if (!this.key) return;
    const key = this.key, language = this.language;
    this.legalService.history(key, language).subscribe({
      next: list => {
        if (this.key === key && this.language === language) this.history = list;
      },
      error: err => {
        console.error('Could not load the history of the legal text', err);
        this.history = [];
      },
    });
  }

  /** A draft being written is not lost without a confirmation. */
  private confirmLeave(): boolean {
    return !this.editing || this.draft === (this.current?.content ?? '')
      || confirm(this.languageService.msg('admin_legal_leave_confirm'));
  }
}
