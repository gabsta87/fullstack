import {AfterViewInit, ChangeDetectionStrategy, ChangeDetectorRef, Component, ElementRef, EventEmitter, HostListener, Input, OnChanges, OnDestroy, Output} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {IonButton, IonIcon, IonSelect, IonSelectOption} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {chevronBackOutline, chevronForwardOutline, locationOutline, todayOutline, trashOutline} from 'ionicons/icons';
import {GeographicZone} from '../../models/filter.model';
import {LanguageManagerService} from '../../services/language-manager.service';
import {
  addDays, applyBrush, brushMode, BrushMode, PRESENCE_HORIZON_DAYS, PresenceStay, presenceToday, toDayMap, toStays,
  upcomingStays
} from '../../utils/presence';

interface DayCell {
  iso: string;
  day: number;
  zoneId: number | null;
  past: boolean;
  outside: boolean;
}

interface MonthView {
  key: string;
  title: string;
  /** Leading empty cells (weeks start on Monday). */
  offset: number[];
  days: DayCell[];
}

/** Colors of the zones in the calendar (by order of appearance), readable with white text. */
const ZONE_COLORS = ['#8b6f5c', '#4f7cac', '#4e8f62', '#b0605e', '#7d64a8', '#b07d32', '#3f8a8c', '#a0577f'];

/**
 * Presence calendar: the days an advertiser expects to be in a city (a forecast, never a booking).
 * Editable: a click on a first day, then on a last day marks the days in the chosen city; the same gesture started
 * on a marked day erases them (shorten, split or remove a stay); the same day twice marks one day.
 * Read-only: what visitors see on the profile.
 */
@Component({
  selector: 'app-presence-calendar',
  imports: [FormsModule, IonButton, IonIcon, IonSelect, IonSelectOption],
  templateUrl: './presence-calendar.component.html',
  styleUrls: ['./presence-calendar.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class PresenceCalendarComponent implements OnChanges, AfterViewInit, OnDestroy {
  @Input() stays: PresenceStay[] | null | undefined = [];
  @Input() editable = false;
  /** Zones offered for a stay (editable mode): regions and their cities. */
  @Input() zones: GeographicZone[] = [];
  /** The profile's zone: the city chosen at first. */
  @Input() homeZoneId: number | null = null;
  /** Months shown side by side at most: only one when there is no room for two (never stacked). */
  @Input() months = 2;
  /** Months actually shown, from the width available. */
  shownMonths = 1;
  private resizeObserver?: ResizeObserver;
  /** Width a month needs (its grid, the gap and the arrows), in pixels. */
  private static readonly MONTH_WIDTH = 260;
  @Input() busy = false;

  @Output() staysChange = new EventEmitter<PresenceStay[]>();

  today = presenceToday();
  lastDay = addDays(this.today, PRESENCE_HORIZON_DAYS);
  dayMap = new Map<string, number>();
  /** First month shown (yyyy-mm-01). */
  firstMonth = this.today.slice(0, 8) + '01';
  view: MonthView[] = [];
  weekdays: string[] = [];

  brushZoneId: number | null = null;
  anchor: string | null = null;
  mode: BrushMode = 'paint';
  hover: string | null = null;

  zoneOptions: { id: number; label: string; name: string }[] = [];
  private zoneNames = new Map<number, string>();
  private colorOf = new Map<number, string>();

  constructor(protected languageService: LanguageManagerService, private host: ElementRef<HTMLElement>,
              private changes: ChangeDetectorRef) {
    addIcons({chevronBackOutline, chevronForwardOutline, locationOutline, todayOutline, trashOutline});
  }

  ngAfterViewInit(): void {
    this.fitMonths(this.host.nativeElement.clientWidth);
    if (typeof ResizeObserver === 'undefined') return;
    this.resizeObserver = new ResizeObserver(entries => this.fitMonths(entries[0].contentRect.width));
    this.resizeObserver.observe(this.host.nativeElement);
  }

  ngOnDestroy(): void {
    this.resizeObserver?.disconnect();
  }

  /** One month, or as many side by side as the width allows (up to `months`). */
  private fitMonths(width: number): void {
    const fit = Math.max(1, Math.min(this.months, Math.floor(width / PresenceCalendarComponent.MONTH_WIDTH)));
    if (fit === this.shownMonths && this.view.length === fit) return;
    this.shownMonths = fit;
    this.build();
    this.changes.detectChanges();
  }

  ngOnChanges(): void {
    this.today = presenceToday();
    this.lastDay = addDays(this.today, PRESENCE_HORIZON_DAYS);
    const upcoming = upcomingStays(this.stays, this.today);
    this.dayMap = toDayMap(upcoming);
    this.zoneOptions = [];
    this.zoneNames.clear();
    for (const region of this.zones ?? []) {
      this.zoneOptions.push({id: region.id, label: region.name, name: region.name});
      this.zoneNames.set(region.id, region.name);
      for (const city of region.subZones ?? []) {
        this.zoneOptions.push({id: city.id, label: ' ' + city.name, name: city.name});
        this.zoneNames.set(city.id, city.name);
      }
    }
    for (const stay of upcoming) if (stay.zoneName && !this.zoneNames.has(stay.zoneId)) this.zoneNames.set(stay.zoneId, stay.zoneName);
    if (this.brushZoneId == null || !this.zoneNames.has(this.brushZoneId)) {
      this.brushZoneId = this.homeZoneId ?? this.zoneOptions[0]?.id ?? null;
    }
    // Visitors see the first month with a stay (a calendar starting next spring would look empty otherwise)
    if (!this.editable && upcoming.length) this.firstMonth = upcoming[0].start.slice(0, 8) + '01';
    this.assignColors();
    this.build();
  }

  /** Colors by order of appearance; the city being chosen gets one too (for the legend and the preview). */
  private assignColors(): void {
    this.colorOf.clear();
    const ids = toStays(this.dayMap).map(s => s.zoneId);
    if (this.editable && this.brushZoneId != null) ids.push(this.brushZoneId);
    for (const id of ids) if (!this.colorOf.has(id)) this.colorOf.set(id, ZONE_COLORS[this.colorOf.size % ZONE_COLORS.length]);
  }

  private locale(): string {
    const code = (this.languageService.currentCode || 'fr').toLowerCase();
    return code === 'ua' ? 'uk' : code;
  }

  build(): void {
    const locale = this.locale();
    const weekdayFormat = new Intl.DateTimeFormat(locale, {weekday: 'narrow', timeZone: 'UTC'});
    // 2024-01-01 was a Monday
    this.weekdays = Array.from({length: 7}, (_, i) => weekdayFormat.format(new Date(Date.UTC(2024, 0, 1 + i))));
    const titleFormat = new Intl.DateTimeFormat(locale, {month: 'long', year: 'numeric', timeZone: 'UTC'});
    this.view = [];
    let month = this.firstMonth;
    for (let m = 0; m < this.shownMonths; m++) {
      const [y, mo] = month.split('-').map(Number);
      const first = new Date(Date.UTC(y, mo - 1, 1));
      const length = new Date(Date.UTC(y, mo, 0)).getUTCDate();
      const offset = (first.getUTCDay() + 6) % 7;
      const days: DayCell[] = [];
      for (let d = 1; d <= length; d++) {
        const iso = `${month.slice(0, 8)}${String(d).padStart(2, '0')}`;
        days.push({iso, day: d, zoneId: this.dayMap.get(iso) ?? null, past: iso < this.today, outside: iso > this.lastDay});
      }
      this.view.push({key: month, title: titleFormat.format(first), offset: Array(offset).fill(0), days});
      month = this.shiftMonth(month, 1);
    }
  }

  private shiftMonth(month: string, by: number): string {
    const [y, m] = month.split('-').map(Number);
    const d = new Date(Date.UTC(y, m - 1 + by, 1));
    return d.toISOString().slice(0, 10);
  }

  get canGoBack(): boolean {
    return this.firstMonth > this.today.slice(0, 8) + '01';
  }

  get canGoForward(): boolean {
    return this.shiftMonth(this.firstMonth, this.shownMonths) <= this.lastDay;
  }

  move(by: number): void {
    this.firstMonth = this.shiftMonth(this.firstMonth, by);
    this.build();
  }

  colorFor(zoneId: number | null): string | null {
    return zoneId == null ? null : this.colorOf.get(zoneId) ?? ZONE_COLORS[0];
  }

  zoneName(zoneId: number | null): string {
    return zoneId == null ? '' : this.zoneNames.get(zoneId) ?? '';
  }

  /** Zones of the stays shown, for the legend. */
  get legend(): { id: number; name: string; color: string }[] {
    const ids = new Set(toStays(this.dayMap).map(s => s.zoneId));
    return [...ids].map(id => ({id, name: this.zoneName(id), color: this.colorFor(id)!}));
  }

  /** The day is in the range of the gesture under way (preview). */
  inPreview(iso: string): boolean {
    if (!this.anchor) return false;
    const end = this.hover ?? this.anchor;
    const from = this.anchor <= end ? this.anchor : end;
    const to = this.anchor <= end ? end : this.anchor;
    return iso >= from && iso <= to && iso >= this.today && iso <= this.lastDay;
  }

  dayLabel(cell: DayCell): string {
    const date = new Intl.DateTimeFormat(this.locale(), {weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC'})
      .format(new Date(cell.iso + 'T00:00:00Z'));
    return cell.zoneId != null ? `${date} : ${this.zoneName(cell.zoneId)}` : date;
  }

  onDay(cell: DayCell): void {
    if (!this.editable || this.busy || cell.past || cell.outside || this.brushZoneId == null) return;
    if (!this.anchor) {
      this.anchor = cell.iso;
      this.mode = brushMode(this.dayMap, cell.iso);
      this.hover = cell.iso;
      return;
    }
    const map = applyBrush(this.dayMap, this.anchor, cell.iso, this.mode, this.brushZoneId, this.today);
    this.anchor = null;
    this.hover = null;
    this.commit(map);
  }

  /** "I'm here from today": the gesture starts today, only the last day is left to click. */
  startToday(): void {
    if (this.busy || this.brushZoneId == null) return;
    this.firstMonth = this.today.slice(0, 8) + '01';
    this.anchor = this.today;
    this.mode = 'paint';
    this.hover = this.today;
    this.build();
  }

  clearAll(): void {
    if (this.busy) return;
    this.anchor = null;
    this.commit(new Map());
  }

  @HostListener('document:keydown.escape')
  cancel(): void {
    this.anchor = null;
    this.hover = null;
  }

  onBrushZone(id: number): void {
    this.brushZoneId = id;
    this.assignColors();
  }

  private commit(map: Map<string, number>): void {
    this.dayMap = map;
    this.assignColors();
    this.build();
    this.staysChange.emit(toStays(map));
  }

  get hint(): string {
    if (!this.anchor) return this.languageService.msg('presence_hint_start');
    return this.languageService.msg(this.mode === 'erase' ? 'presence_hint_erase_end' : 'presence_hint_end');
  }
}
