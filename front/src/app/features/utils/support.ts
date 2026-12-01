import {TicketStatus} from '../models/support.model';

/** Translation key (section "support") of the error shown after a refused message. */
export function supportErrorKey(httpStatus: number, action: 'open' | 'reply'):
  'error_open_limit' | 'error_rate_limit' | 'error_full' | 'error_generic' {
  if (httpStatus === 429) return 'error_rate_limit';
  if (httpStatus === 409) return action === 'open' ? 'error_open_limit' : 'error_full';
  return 'error_generic';
}

/** Translation key of a ticket status (same keys in "support" and "admin.support"). */
export function ticketStatusKey(status: TicketStatus): 'status_open' | 'status_answered' | 'status_closed' {
  switch (status) {
    case 'OPEN': return 'status_open';
    case 'ANSWERED': return 'status_answered';
    case 'CLOSED': return 'status_closed';
  }
}

/** A message is sent only when it has visible text and fits the backend limit. */
export function canSend(text: string | null | undefined, max: number): boolean {
  const trimmed = (text ?? '').trim();
  return trimmed.length > 0 && trimmed.length <= max;
}
