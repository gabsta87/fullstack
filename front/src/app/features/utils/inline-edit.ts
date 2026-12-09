/**
 * Editing of one table cell in place (services and zones tabs, like phpMyAdmin): double click or Enter on the cell
 * starts it, Enter or leaving the field saves, Escape cancels. One cell at a time, identified by a kind (which column)
 * and the id of the row.
 */
export class InlineEdit<K extends string> {
  editing: { kind: K; id: number } | null = null;
  /** Text of the field being edited. */
  value = '';

  /** root: where the field (input.inline-edit) is looked for, to focus it once shown. */
  constructor(private readonly root: () => HTMLElement) {}

  isEditing(kind: K, id: number): boolean {
    return this.editing?.kind === kind && this.editing.id === id;
  }

  /** Returns true: usable at the end of a template expression ("... && edit.start(...)"). */
  start(kind: K, id: number, value: string): boolean {
    this.editing = { kind, id };
    this.value = value;
    setTimeout(() => {
      const input = this.root().querySelector<HTMLInputElement>('input.inline-edit');
      input?.focus();
      input?.select();
    });
    return true;
  }

  cancel(): void {
    this.editing = null;
  }

  /**
   * Ends the edit of the row `id` and gives what to save (the kind and the trimmed text). Enter, then the blur it
   * causes, both call it: only the first one gets something (null otherwise).
   */
  finish(id: number): { kind: K; value: string } | null {
    const editing = this.editing;
    if (!editing || editing.id !== id) return null;
    this.editing = null;
    return { kind: editing.kind, value: this.value.trim() };
  }
}
