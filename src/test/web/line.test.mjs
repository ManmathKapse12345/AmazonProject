// Run: node --test "src/test/web/*.test.mjs"
import test from 'node:test';
import assert from 'node:assert/strict';
import { handovers, instruction, late, nextStep, say, slips } from '../../../web/line.js';

const line = {
  children: [
    { roll: '8', have: null, need: 24, reusable: false },
    { roll: '52', have: 36, need: 40, reusable: true },
    { roll: '14', have: 24, need: 36, reusable: true },
    { roll: '77', have: 30, need: 32, reusable: true },
  ],
  plan: { chains: [
    { startSize: 40, bought: true, rolls: ['52', '14', '8'] },
    { startSize: 32, bought: true, rolls: ['77'] },
  ] },
};

test('each child gets their own size and passes their old one to the next child in the same chain', () => {
  assert.deepEqual(handovers(line), [
    { roll: '52', gets: 40, gives: 36, to: '14' },
    { roll: '14', gets: 36, gives: 24, to: '8' },
    { roll: '8', gets: 24, gives: null, to: null },
    { roll: '77', gets: 32, gives: 30, to: null },
  ]);
});

test('the sentence never says that a child had no sweater', () => {
  assert.deepEqual(handovers(line).map(say), [
    'Roll 52 gets the 40. Their 36 goes to Roll 14.',
    'Roll 14 gets the 36. Their 24 goes to Roll 8.',
    'Roll 8 gets the 24.',
    'Roll 77 gets the 32.',
  ]);
});

test('an empty plan has no handovers', () => {
  assert.deepEqual(handovers({ children: [], plan: { chains: [] } }), []);
});

// ---- Line day ----

const day = {
  children: [
    { roll: '52', have: 36, need: 40, reusable: true },
    { roll: '14', have: 24, need: 36, reusable: true },
    { roll: '8', have: null, need: 24, reusable: false },
    { roll: '9', have: 22, need: 24, reusable: true },
    { roll: '30', have: 34, need: 38, reusable: true },
    { roll: '31', have: 34, need: 36, reusable: true },
  ],
  status: { 52: 'DONE', 14: 'WAITING', 8: 'WAITING', 9: 'WAITING', 30: 'SKIPPED', 31: 'SKIPPED' },
  inHand: { 38: 1, 24: 1 },
  plan: { chains: [{ startSize: 38, bought: false, rolls: ['14', '8'] }, { startSize: 24, bought: false, rolls: ['9'] }] },
};

test('whoever the last sweater was taken back for is called next, even if the planner swapped equal sizes', () => {
  // Seen on the live API: roll 28 gave back a 36 "for Roll 9", then the planner sent that 36 to roll 13
  // and had roll 9 wait for roll 44's 36. Both are a 36, so roll 9 can still be next.
  const child = (roll, have, need) => ({ roll, have, need, reusable: true });
  const line = {
    children: [child('44', 36, 38), child('9', 34, 36), child('13', 34, 36)],
    inHand: { 38: 1, 36: 1 },
    plan: { chains: [{ startSize: 38, bought: false, rolls: ['44', '9'] }, { startSize: 36, bought: false, rolls: ['13'] }] },
  };
  assert.equal(nextStep(line, '9').roll, '9');
  assert.equal(nextStep(line, null).roll, '44', 'nobody is waiting for a sweater just taken back');
  assert.equal(nextStep(line, '77').roll, '44', 'that child is no longer in the plan');
  assert.equal(nextStep({ ...line, inHand: { 38: 1 } }, '9').roll, '44', 'their size is not in hand');
  assert.equal(nextStep({ ...line, plan: { chains: [] } }, '9'), null);
});

test('the instruction gives the new sweater first and only then takes the old one back', () => {
  assert.deepEqual(instruction({ roll: '14', gets: 36, gives: 24, to: '8' }).en,
    ['Roll 14 gets the 36.', 'Then take back their 24 for Roll 8.']);
});

test('a child who had none gets the same words as a child whose old sweater nobody needs', () => {
  const hadNone = instruction({ roll: '8', gets: 24, gives: null, to: null });
  const notNeeded = instruction({ roll: '8', gets: 24, gives: 22, to: null });
  assert.deepEqual(hadNone, notNeeded);
});

test('a child marked absent can still be served while their size is in hand', () => {
  assert.deepEqual(late(day), [{ roll: '30', gets: 38, gives: 34, to: null }]); // roll 31 needs a 36, not in hand
});

test('slips go by roll number and say only the size to receive', () => {
  // With few sweaters, every child with nothing to hand over is a child who had none,
  // so a slip must not say what to hand over, and the order must not show the chains.
  const child = (roll, have, need) => ({ roll, have, need, reusable: have !== null });
  const line = {
    children: [child('10', 36, 38), child('7B', 28, 32), child('9', null, 36), child('2', 30, 34), child('41', 26, 30), child('5', 30, 30)],
    plan: { chains: [{ startSize: 38, bought: true, rolls: ['10', '9'] }, { startSize: 34, bought: true, rolls: ['2', '41'] }, { startSize: 32, bought: true, rolls: ['7B'] }] },
  };
  assert.deepEqual(slips(line), [
    { roll: '2', size: 34 }, { roll: '7B', size: 32 }, { roll: '9', size: 36 }, { roll: '10', size: 38 }, { roll: '41', size: 30 },
  ]);
  assert.deepEqual(slips({ ...line, plan: { chains: [] } }), []);
});
