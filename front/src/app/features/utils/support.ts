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

/** Active conversations first, then the closed ones; in each group the most recent (last message) first. */
export function sortTickets<T extends { status: TicketStatus; lastMessageAt: string }>(tickets: T[]): T[] {
  const closed = (t: T) => t.status === 'CLOSED' ? 1 : 0;
  return [...tickets].sort((a, b) => closed(a) - closed(b) || b.lastMessageAt.localeCompare(a.lastMessageAt));
}

/** The conversation opened first: the most recent one still active (not closed), else the most recent one. */
export function defaultTicket<T extends { status: TicketStatus; lastMessageAt: string }>(tickets: T[]): T | null {
  return sortTickets(tickets)[0] ?? null;
}
