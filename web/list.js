/** The class list. A child is { roll, have, need }; have is null when they have no usable sweater. */
export const SIZES = Array.from({ length: 13 }, (_, i) => 20 + 2 * i); // 20 to 44, the same as the planner

export const fits = c => c.have !== null && c.have >= c.need;

export const toSend = list => list.filter(c => !fits(c))
  .map(({ roll, have, need }) => ({ roll, have, need, reusable: have !== null }));

/** Returns a new list, or throws a message for the teacher and adds nobody. */
export function add(list, children) {
  const rolls = new Set(list.map(c => c.roll));
  const added = children.map(c => {
    const roll = c.roll.trim();
    if (!roll) throw new Error('Type a roll number first.');
    if (!/\d/.test(roll) || roll.length > 12) {
      throw new Error(`"${roll}" must be a roll number, not a name, and at most 12 characters.`);
    }
    if (rolls.has(roll)) throw new Error(`Roll ${roll} is already in the list.`);
    rolls.add(roll);
    return { ...c, roll };
  });
  return [...list, ...added];
}

export function nextRoll(list, roll) {
  const rolls = new Set(list.map(c => c.roll));
  if (!/\d$/.test(roll)) return '';
  do {
    roll = roll.replace(/\d+$/, n => String(Number(n) + 1).padStart(n.length, '0'));
  } while (rolls.has(roll));
  return roll;
}

/** Rows of roll, size now, size needed, copied from a spreadsheet or typed with commas. */
export function parse(text) {
  const children = [];
  text.split(/\r?\n/).forEach((row, i) => {
    if (!row.trim() || (i === 0 && !/\d/.test(row))) return; // blank, or a heading
    const cells = row.split(/[\t,;]/).map(cell => cell.trim());
    const line = `Line ${i + 1}`;
    if (cells.length < 3) throw new Error(`${line} needs three values: roll, size now, size needed.`);
    const size = cell => {
      if (!SIZES.includes(Number(cell))) {
        throw new Error(`${line}: "${cell}" is not a size. Use an even number from 20 to 44, or none.`);
      }
      return Number(cell);
    };
    const [roll, have, need] = cells;
    if (!need) throw new Error(`${line}: the size needed is missing.`);
    children.push({ roll, have: /^(|0|-|no|none)$/i.test(have) ? null : size(have), need: size(need) });
  });
  if (!children.length) throw new Error('There are no children in those rows.');
  return children;
}

/**
 * What a careful teacher could do without the app: buy the biggest size still needed, then keep passing to the
 * child who gives back the biggest sweater someone is waiting for. If there is no such child, the line ends with
 * a child who has none. Takes the children sent to the planner.
 */
export function careful(children, budget) {
  const left = [...children];
  const gives = c => (c.reusable ? c.have : 0);
  const rank = c => (c.have === null ? 1 : left.some(other => other.need === gives(c)) ? gives(c) : 0);
  let fitted = 0;
  let hadNone = 0;
  for (let i = 0; i < budget && left.length; i++) {
    let size = Math.max(...left.map(c => c.need));
    while (size) {
      const next = left.filter(c => c.need === size).sort((a, b) => rank(b) - rank(a))[0];
      if (!next) break;
      left.splice(left.indexOf(next), 1);
      fitted++;
      if (next.have === null) hadNone++;
      size = gives(next);
    }
  }
  return { fitted, hadNone };
}
