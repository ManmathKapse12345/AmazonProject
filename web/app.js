import { handovers, say } from './line.js';

const API = 'https://j9y4zbc9of.execute-api.ap-southeast-2.amazonaws.com';

const SAMPLE = [
  { roll: '52', have: 36, need: 40, reusable: true },
  { roll: '14', have: 32, need: 36, reusable: true },
  { roll: '31', have: 28, need: 32, reusable: true },
  { roll: '22', have: 24, need: 28, reusable: true },
  { roll: '8', have: null, need: 24, reusable: false },
];
const LOOKS = [
  { skin: '#8d5a34' }, { skin: '#a8703f', plaits: true }, { skin: '#74462a' },
  { skin: '#96623a', plaits: true }, { skin: '#a8703f' },
];

const NECK = 50; // in drawing units: sweaters hang from here
const TALL = 190;
const scale = size => 1 - (40 - size) / 40;
const list = document.getElementById('children');
const steps = document.getElementById('steps');
const status = document.getElementById('status');
const button = document.getElementById('add');
let busy = false;

const sweater = size => `
  <path class="sleeves" d="M33 62 23 100M67 62 77 100"/>
  <path class="body" d="M31 55 42 51 50 67 58 51 69 55 73 116H27Z"/>
  <path class="stripe" d="M41 50 50 67 59 50M27 110H73"/>
  <text x="50" y="97">${size}</text>`;

function draw(i, wears) {
  const { roll, need } = SAMPLE[i];
  const { skin, plaits } = LOOKS[i];
  const fits = wears === need;
  const small = wears ? scale(wears) / scale(need) : 1;
  const li = list.children[i];
  li.className = fits ? 'fits' : '';
  li.style.setProperty('--f', scale(need));
  li.innerHTML = `
    <svg viewBox="0 0 100 ${TALL}" aria-hidden="true">
      <path class="limb" stroke="${skin}" d="M41 130V172M59 130V172"/>
      <path class="socks" d="M41 164V178M59 164V178"/>
      <path class="shoes" d="M31 186q0-9 10-9h6v9zM69 186q0-9-10-9h-6v9z"/>
      <path class="uniform" d="${plaits ? 'M31 106H69L76 146H24Z' : 'M31 106H69L70 144H52L50 128 48 144H30Z'}"/>
      <path class="shirt" d="M32 55 44 50H56L68 55 70 120H30Z"/>
      <path class="limb" stroke="${skin}" d="${wears ? 'M28 80 22 109M72 80 78 109' : 'M29 76 30 92 56 88M71 76 70 98 44 99'}"/>
      <path class="shirtsleeves" d="M34 61 29 77M66 61 71 77"/>
      <path fill="${skin}" d="M44 40H56V51L50 59 44 51Z"/>
      ${plaits ? '<path class="hair" d="M31 28 26 60 33 60ZM69 28 74 60 67 60Z"/><path class="ribbon" d="M24 56h11v6H24zM65 56h11v6H65z"/>' : ''}
      <circle cx="50" cy="28" r="18" fill="${skin}"/>
      <path class="hair" d="M31 29Q29 7 50 7T69 29Q62 17 50 18T31 29Z"/>
      <path class="face" d="M43 29v1M57 29v1${fits ? 'M43 36q7 6 14 0' : 'M45 38h10'}"/>
      ${wears ? `<g class="sweater" transform="translate(50 ${NECK}) scale(${small}) translate(-50 ${-NECK})">${sweater(wears)}</g>` : ''}
    </svg>
    <p><strong>Roll ${roll}</strong>
      <span class="unseen">${wears ? `wears ${wears},` : 'has no sweater,'}</span>
      ${fits ? `${need} fits` : `needs ${need}`}</p>`;
}

function reset() {
  button.textContent = 'Add one sweater';
  steps.replaceChildren();
  list.replaceChildren(...SAMPLE.map(() => document.createElement('li')));
  SAMPLE.forEach((child, i) => draw(i, child.have));
}

async function plan(children, budget) {
  let reply;
  try {
    reply = await fetch(`${API}/lines`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ children, budget }),
      signal: AbortSignal.timeout(15000),
    });
  } catch {
    throw new Error('Could not reach the planner. Check your internet, then tap again.');
  }
  const { error, token, line } = await reply.json().catch(() => ({}));
  if (!line) {
    throw new Error(error ?? 'The planner is busy. Wait a moment, then tap again.');
  }
  fetch(`${API}/lines/${token}`, { method: 'DELETE' }).catch(() => {}); // a sample line is not kept
  return line;
}

/** Where a loose sweater must be drawn to hang from the neck of child i. */
function neckOf(i, size) {
  const box = list.children[i].querySelector('svg').getBoundingClientRect();
  const width = box.width * scale(size) / scale(SAMPLE[i].need);
  const unit = box.width / 100;
  return {
    width,
    x: box.left + scrollX + (box.width - width) / 2,
    y: box.top + scrollY + NECK * unit - NECK * width / 100,
  };
}

async function fly(size, from, to) {
  const loose = document.createElement('div');
  loose.className = 'loose';
  loose.style.width = `${to.width}px`;
  loose.innerHTML = `<svg viewBox="0 0 100 ${TALL}" aria-hidden="true"><g class="sweater">${sweater(size)}</g></svg>`;
  document.body.append(loose);
  const at = (x, y) => ({ transform: `translate(${x}px, ${y}px)` });
  await loose.animate(
    [at(from.x, from.y), at((from.x + to.x) / 2, Math.min(from.y, to.y) - to.width * 0.35), at(to.x, to.y)],
    { duration: 750, easing: 'ease-in-out', fill: 'forwards' },
  ).finished;
  loose.remove();
}

async function add() {
  if (busy) return;
  busy = true;
  button.setAttribute('aria-disabled', 'true');
  reset();
  status.textContent = 'Working out which size to buy.';
  try {
    const line = await plan(SAMPLE, 1);
    const moves = handovers(line);
    const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
    status.textContent = `Buy a size ${line.plan.buy[0]}.`;
    list.scrollIntoView({ block: 'nearest' });

    const start = button.getBoundingClientRect();
    let from = { x: start.left + scrollX + start.width / 2 - 50, y: start.top + scrollY - 83 };
    for (const move of moves) {
      const i = SAMPLE.findIndex(c => c.roll === move.roll);
      if (!still) await fly(move.gets, from, neckOf(i, move.gets));
      draw(i, move.gets);
      const step = document.createElement('li');
      step.textContent = say(move);
      steps.append(step);
      if (move.gives) from = neckOf(i, move.gives);
    }

    const last = SAMPLE.find(c => c.have === null);
    status.textContent = `You bought one sweater, and ${line.plan.fitted} children now have one that fits. `
      + `Buying the ${last.need} that Roll ${last.roll} needed would have helped only Roll ${last.roll}.`;
    button.textContent = 'Show it again';
  } catch (e) {
    status.textContent = e.message;
  } finally {
    button.removeAttribute('aria-disabled');
    busy = false;
  }
}

reset();
button.addEventListener('click', add);
fetch(`${API}/lines/wake`).catch(() => {}); // answers 404, but starts the API before the first tap
