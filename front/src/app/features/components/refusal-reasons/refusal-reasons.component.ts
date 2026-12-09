import {ChangeDetectionStrategy, Component, EventEmitter, Input, Output} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {LanguageManagerService} from '../../services/language-manager.service';
import {InputLimits} from '../../utils/input-limits';
import {appendReason} from '../../utils/refusal-reasons';

/**
 * Refusal reason: ready-made reasons (translation keys, one click adds the text in the admin's language)
 * and a free text, which the advertiser reads. Used by the review modals and the small refusal modal.
 */
@Component({
  selector: 'app-refusal-reasons',
  templateUrl: './refusal-reasons.component.html',
  styleUrls: ['./refusal-reasons.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule],
})
export class RefusalReasonsComponent {
  /** Translation keys of the ready-made reasons. */
  @Input() reasons: string[] = [];
  @Input() reason = '';
  @Output() reasonChange = new EventEmitter<string>();
  @Input() placeholderKey = 'age_review_reason_placeholder';

  readonly max = InputLimits.REASON_MAX;

  constructor(protected languageService: LanguageManagerService) {}

  add(key: string) {
    this.set(appendReason(this.reason, this.languageService.msg(key), this.max));
  }

  set(value: string) {
    this.reason = value;
    this.reasonChange.emit(value);
  }
}
