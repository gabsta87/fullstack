import {loadUserColumns, saveUserColumns, USER_COLUMNS} from './user-columns';

describe('user table columns', () => {
  function memory(initial: string | null = null) {
    let value = initial;
    return {getItem: () => value, setItem: (_: string, v: string) => value = v};
  }

  it('shows every column until the admin chooses', () => {
    expect(loadUserColumns(memory())).toEqual([...USER_COLUMNS]);
    expect(loadUserColumns(memory('not json'))).toEqual([...USER_COLUMNS]);
    expect(loadUserColumns(memory('{"a":1}'))).toEqual([...USER_COLUMNS]);
  });

  it('keeps the choice, in the table order, without unknown names', () => {
    const store = memory();
    expect(saveUserColumns(['status', 'email', 'id', 'bogus'], store)).toEqual(['email', 'status']);
    expect(loadUserColumns(store)).toEqual(['email', 'status']);
    saveUserColumns([], store);
    expect(loadUserColumns(store)).toEqual([]);
  });
});
