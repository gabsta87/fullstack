import {AGE_REFUSAL_REASONS, appendReason, PHOTO_REFUSAL_REASONS} from './refusal-reasons';

describe('appendReason', () => {
  it('starts the text, then adds after a space', () => {
    expect(appendReason('', 'Blurry.', 100)).toBe('Blurry.');
    expect(appendReason('  Blurry. ', 'Expired.', 100)).toBe('Blurry. Expired.');
  });

  it('never adds the same reason twice', () => {
    expect(appendReason('Blurry.', 'Blurry.', 100)).toBe('Blurry.');
  });

  it('keeps the text unchanged when the reason would not fit', () => {
    expect(appendReason('x'.repeat(95), 'Expired.', 100)).toBe('x'.repeat(95));
  });

  it('has reasons for both kinds of certification', () => {
    expect(PHOTO_REFUSAL_REASONS.length).toBeGreaterThan(0);
    expect(AGE_REFUSAL_REASONS.length).toBeGreaterThan(0);
  });
});
