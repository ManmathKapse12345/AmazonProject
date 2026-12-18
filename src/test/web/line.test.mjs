// Run: node --test "src/test/web/*.test.mjs"
import test from 'node:test';
import assert from 'node:assert/strict';
import { handovers, say } from '../../../web/line.js';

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
