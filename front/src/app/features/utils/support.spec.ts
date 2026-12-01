import { canSend, supportErrorKey, ticketStatusKey } from './support';

describe('support utils', () => {
  it('maps refused messages to a translated reason', () => {
    expect(supportErrorKey(409, 'open')).toBe('error_open_limit');  // 5 tickets already waiting
    expect(supportErrorKey(409, 'reply')).toBe('error_full');       // conversation full
    expect(supportErrorKey(429, 'open')).toBe('error_rate_limit');
    expect(supportErrorKey(429, 'reply')).toBe('error_rate_limit');
    expect(supportErrorKey(400, 'reply')).toBe('error_generic');
    expect(supportErrorKey(0, 'open')).toBe('error_generic');       // network error
  });

  it('gives one label per ticket state', () => {
    expect(ticketStatusKey('OPEN')).toBe('status_open');
    expect(ticketStatusKey('ANSWERED')).toBe('status_answered');
    expect(ticketStatusKey('CLOSED')).toBe('status_closed');
  });

  it('sends only visible text within the limit', () => {
    expect(canSend('Hello', 10)).toBeTrue();
    expect(canSend('  Hello  ', 5)).toBeTrue();     // spaces around do not count
    expect(canSend('', 10)).toBeFalse();
    expect(canSend(' \n\t ', 10)).toBeFalse();
    expect(canSend(null, 10)).toBeFalse();
    expect(canSend(undefined, 10)).toBeFalse();
    expect(canSend('x'.repeat(11), 10)).toBeFalse();
  });
});
