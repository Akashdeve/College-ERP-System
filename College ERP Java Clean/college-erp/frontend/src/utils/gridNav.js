// Keyboard movement for entry grids. Inputs that take part are marked with
// data-nav, data-row (the row number) and data-col (the column name).
//
//   Left / Right   previous / next cell (wraps to the next row's first cell)
//   Up / Down      same column, row above / below
//   Enter          down (Shift+Enter goes up)
//
// Text boxes only move on Left/Right when the cursor is at the edge of the text,
// so editing inside a cell still works.

function navInputs(grid) {
  return Array.from(grid.querySelectorAll('input[data-nav]')).filter((el) => !el.disabled && !el.readOnly);
}

export function findGridTarget(grid, from, key, shift = false) {
  const all = navInputs(grid);
  const cols = [...new Set(all.map((el) => el.dataset.col))];
  const colIndex = (el) => cols.indexOf(el.dataset.col);
  const ordered = [...all].sort(
    (a, b) => Number(a.dataset.row) - Number(b.dataset.row) || colIndex(a) - colIndex(b)
  );
  const pos = ordered.indexOf(from);
  if (pos < 0) return null;

  if (key === 'ArrowRight') return ordered[pos + 1] || null;
  if (key === 'ArrowLeft') return ordered[pos - 1] || null;

  const dir = key === 'ArrowUp' || (key === 'Enter' && shift) ? -1 : 1;
  const rows = all.map((el) => Number(el.dataset.row));
  const minRow = Math.min(...rows);
  const maxRow = Math.max(...rows);
  const col = from.dataset.col;
  for (let r = Number(from.dataset.row) + dir; r >= minRow && r <= maxRow; r += dir) {
    const found = ordered.find((el) => Number(el.dataset.row) === r && el.dataset.col === col);
    if (found) return found;
  }
  return null;
}

export function onGridKeyDown(event) {
  const from = event.target;
  if (!from || !from.matches || !from.matches('input[data-nav]')) return;

  const key = event.key;
  if (!['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Enter'].includes(key)) return;

  if ((key === 'ArrowLeft' || key === 'ArrowRight') && from.type !== 'number') {
    const atStart = from.selectionStart === 0 && from.selectionEnd === 0;
    const atEnd = from.selectionStart === from.value.length && from.selectionEnd === from.value.length;
    if (key === 'ArrowLeft' && !atStart) return;
    if (key === 'ArrowRight' && !atEnd) return;
  }

  // Stops number boxes from counting up or down with the arrow keys.
  event.preventDefault();

  const target = findGridTarget(event.currentTarget, from, key, event.shiftKey);
  if (target) {
    target.focus();
    target.select();
  }
}

// Mouse wheel over a focused number box changes its value; stop that.
export function onGridWheel(event) {
  if (event.target && event.target.type === 'number') event.target.blur();
}
