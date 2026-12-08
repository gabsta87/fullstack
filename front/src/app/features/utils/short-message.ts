import {InputLimits} from './input-limits';

/** Quick picks of the refresh window: hearts, smile, flame, peach, lips, stars, kiss, devil, eggplant, drops, flags. */
export const SHORT_MESSAGE_EMOJIS: readonly string[] = [
  '❤️', '😊', '🔥', '🍑', '👄', '✨', '⭐', '💋', '😈', '🍆', '💦',
  '🇨🇭', '🇫🇷', '🇧🇷', '🇮🇹', '🇪🇸', '🇵🇹', '🇩🇪', '🇷🇺', '🇺🇦',
];

/**
 * The message with the emoji added at the end (a space before it when the text ends with a letter), unchanged
 * when it would go over the limit. Lengths count UTF-16 units, like the server and the input's maxlength.
 */
export function appendEmoji(text: string, emoji: string, max = InputLimits.SHORT_DESCRIPTION_MAX): string {
  const base = text ?? '';
  const separator = /[\p{L}\p{N}.,!?]$/u.test(base) ? ' ' : '';
  const next = base + separator + emoji;
  return next.length <= max ? next : base;
}
