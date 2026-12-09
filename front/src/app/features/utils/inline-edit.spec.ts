import {InlineEdit} from './inline-edit';

describe('InlineEdit', () => {
  let root: HTMLElement;
  let edit: InlineEdit<'name' | 'desc'>;

  beforeEach(() => {
    root = document.createElement('div');
    edit = new InlineEdit(() => root);
  });

  it('edits one cell at a time', () => {
    edit.start('name', 1, 'Massage');
    expect(edit.isEditing('name', 1)).toBeTrue();
    expect(edit.isEditing('desc', 1)).toBeFalse();
    expect(edit.isEditing('name', 2)).toBeFalse();
    expect(edit.value).toBe('Massage');
  });

  it('gives the trimmed text once (Enter, then the blur it causes)', () => {
    edit.start('desc', 3, '');
    edit.value = '  Relaxing  ';
    expect(edit.finish(3)).toEqual({ kind: 'desc', value: 'Relaxing' });
    expect(edit.finish(3)).toBeNull();
    expect(edit.isEditing('desc', 3)).toBeFalse();
  });

  it('ignores the end of another row, and a cancelled edit', () => {
    edit.start('name', 1, 'A');
    expect(edit.finish(2)).toBeNull();
    edit.cancel();
    expect(edit.finish(1)).toBeNull();
  });

  it('focuses and selects the field once it is shown', async () => {
    const input = document.createElement('input');
    input.className = 'inline-edit';
    input.value = 'Zurich';
    root.appendChild(input);
    document.body.appendChild(root);
    edit.start('name', 1, 'Zurich');
    await new Promise(resolve => setTimeout(resolve));
    expect(document.activeElement).toBe(input);
    root.remove();
  });
});
