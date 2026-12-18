import test from 'node:test';
import assert from 'node:assert/strict';
import { add, careful, fits, nextRoll, parse, toSend } from '../../../web/list.js';

const child = (roll, have, need) => ({ roll, have, need });

test('a sweater that is the right size or too big fits; none never fits', () => {
  assert.deepEqual([child('1', 32, 32), child('2', 34, 32), child('3', 30, 32), child('4', null, 32)].map(fits),
    [true, true, false, false]);
});

test('only children whose sweater does not fit are sent to the planner', () => {
  assert.deepEqual(toSend([child('1', 32, 32), child('2', 30, 34), child('3', null, 24)]), [
    { roll: '2', have: 30, need: 34, reusable: true },
    { roll: '3', have: null, need: 24, reusable: false },
  ]);
});

test('the same roll number twice is refused by name, and the list is left alone', () => {
  const list = [child('12', 30, 34)];
  assert.throws(() => add(list, [child(' 12 ', 32, 34)]), /Roll 12 is already in the list/);
  assert.deepEqual(list, [child('12', 30, 34)]);
});

test('a name is refused, so children cannot be identified', () => {
  assert.throws(() => add([], [child('Ravi', 30, 34)]), /roll number, not a name/);
  assert.throws(() => add([], [child('Ravi Kumar 12', 30, 34)]), /roll number, not a name/);
  assert.throws(() => add([], [child('  ', 30, 34)]), /Type a roll number/);
});

test('the next roll number follows the last one and skips those already used', () => {
  const list = [child('13', 30, 34)];
  assert.equal(nextRoll(list, '9'), '10');
  assert.equal(nextRoll(list, '12'), '14');
  assert.equal(nextRoll(list, '7B-09'), '7B-10');
  assert.equal(nextRoll(list, '12A'), '');
});

test('reads rows copied from a spreadsheet or typed with commas', () => {
  assert.deepEqual(parse('Roll\tHave\tNeed\r\n52\t36\t40\r\n8\t\t24\r\n'), [child('52', 36, 40), child('8', null, 24)]);
  assert.deepEqual(parse('52, 36, 40\n\n8, none, 24\n9, 0, 26\n10, -, 28'),
    [child('52', 36, 40), child('8', null, 24), child('9', null, 26), child('10', null, 28)]);
});

test('a bad row is named by its line number', () => {
  assert.throws(() => parse('1, 30, 34\n2, 35, 38'), /Line 2: "35" is not a size/);
  assert.throws(() => parse('1, 30, 46'), /Line 1: "46" is not a size/);
  assert.throws(() => parse('Roll, Have, Need\n1, Ravi, 34'), /Line 2: "Ravi" is not a size/);
  assert.throws(() => parse('1, 30'), /Line 1 needs three values/);
  assert.throws(() => parse('1, 30, '), /Line 1: the size needed is missing/);
  assert.throws(() => parse('roll, have, need'), /no children/);
});

test('careful rule: buys the biggest size, then always passes to whoever gives back the biggest', () => {
  const school = toSend([child('1', 36, 40), child('2', 38, 40), child('3', null, 38), child('4', 34, 38), child('5', null, 34)]);
  // 40 to roll 2, 38 to roll 4 rather than roll 3 (who gives nothing back), 34 to roll 5
  assert.deepEqual(careful(school, 1), { fitted: 3, hadNone: 1 });
  // then 40 to roll 1, whose 36 nobody needs
  assert.deepEqual(careful(school, 2), { fitted: 4, hadNone: 1 });
  assert.deepEqual(careful(school, 9), { fitted: 5, hadNone: 2 });
  assert.deepEqual(careful([], 3), { fitted: 0, hadNone: 0 });
});

test('careful rule: a torn sweater is not passed on', () => {
  assert.deepEqual(careful([
    { roll: '1', have: 36, need: 40, reusable: false },
    { roll: '2', have: 32, need: 36, reusable: true },
  ], 1), { fitted: 1, hadNone: 0 });
});

test('careful rule: when nobody needs the old sweater, the new one goes to a child with none', () => {
  // 40 to roll 1, then the 36 to roll 3, because nobody is waiting for roll 2's 22
  const school = toSend([child('1', 36, 40), child('2', 22, 36), child('3', null, 36)]);
  assert.deepEqual(careful(school, 1), { fitted: 2, hadNone: 1 });
});
