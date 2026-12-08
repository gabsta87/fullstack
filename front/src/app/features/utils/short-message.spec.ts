import {appendEmoji, SHORT_MESSAGE_EMOJIS} from './short-message';

describe('appendEmoji', () => {
  it('adds the emoji at the end, after a space when the text ends with a word', () => {
    expect(appendEmoji('', '🔥')).toBe('🔥');
    expect(appendEmoji('Ce soir', '🔥')).toBe('Ce soir 🔥');
    expect(appendEmoji('Ce soir 🔥', '🇧🇷')).toBe('Ce soir 🔥🇧🇷');
  });

  it('never goes over the limit (flags count 4 units)', () => {
    const almost = 'x'.repeat(42);
    expect(appendEmoji(almost, '🔥')).toBe(almost + ' 🔥'); // 42 + space + 2 = 45 is fine
    expect(appendEmoji('x'.repeat(43), '🔥')).toBe('x'.repeat(43)); // 46: unchanged
    expect(appendEmoji('x'.repeat(41), '🇫🇷', 45)).toBe('x'.repeat(41)); // 41 + 1 + 4 = 46
    expect(appendEmoji('x'.repeat(40), '🇫🇷', 45)).toBe('x'.repeat(40) + ' 🇫🇷');
  });

  it('offers every emoji asked for, each short enough', () => {
    expect(SHORT_MESSAGE_EMOJIS.length).toBeGreaterThanOrEqual(12);
    SHORT_MESSAGE_EMOJIS.forEach(e => expect(e.length).toBeLessThanOrEqual(4));
  });
});
