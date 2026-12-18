import { getLine, step } from './api.js';
import { instruction, late, nextStep, slips } from './line.js';
import { SIZES } from './list.js';
import { drawn } from './sweater.js';

const $ = id => document.getElementById(id);
const token = encodeURIComponent(location.hash.slice(1));

let line;
let now; // the handover on screen
let shownAt = 0;
let busy = false;

const children = n => `${n} ${n === 1 ? 'child' : 'children'}`;
const count = status => Object.values(line.status).filter(s => s === status).length;
const progress = () => `${count('DONE')} done, ${line.plan.fitted} to go.`;

function showStart() {
  const buy = size => line.plan.buy.filter(s => s === size).length;
  $('bought').append(...SIZES.map(size => {
    const label = document.createElement('label');
    const input = Object.assign(document.createElement('input'),
      { type: 'number', inputMode: 'numeric', min: 0, max: 50, name: size, value: buy(size) });
    label.append(`${size}`, input);
    return label;
  }));
  $('start').hidden = false;
}

function show(handover) {
  now = handover;
  shownAt = Date.now();
  $('start').hidden = true;
  $('now').hidden = $('answers').hidden = $('share').hidden = !now;
  $('end').hidden = !!now;

  const waiting = late(line).filter(h => h.roll !== now?.roll);
  $('late').hidden = !waiting.length;
  $('lateRolls').replaceChildren(...waiting.map(h => {
    const button = Object.assign(document.createElement('button'),
      { type: 'button', className: 'quiet', textContent: `Roll ${h.roll} is here` });
    button.addEventListener('click', () => {
      $('said').textContent = progress();
      show(h);
      $('done').focus();
    });
    return button;
  }));

  $('slips').replaceChildren(...slips(line).map(({ roll, size }) => {
    const slip = $('slip').content.cloneNode(true);
    slip.querySelector('.size').innerHTML = drawn(size, 6);
    slip.querySelector('.roll').textContent = roll;
    slip.querySelectorAll('.number').forEach(e => { e.textContent = size; });
    return slip;
  }));
  $('print').hidden = !$('slips').children.length;

  if (now) {
    const { en, hi } = instruction(now);
    $('hanging').innerHTML = drawn(now.gets, 7.8);
    [$('give').textContent, $('take').textContent] = en;
    [$('giveHi').textContent, $('takeHi').textContent] = hi;
    return;
  }
  const spare = Object.entries(line.inHand).map(([size, n]) => `${n} of size ${size}`).join(', ');
  const still = count('WAITING');
  $('total').textContent = [
    `${children(count('DONE'))} got a sweater that fits.`,
    still && `${children(still)} on the list still ${still === 1 ? 'needs' : 'need'} one.`,
    spare && `Sweaters left with you: ${spare}.`,
  ].filter(Boolean).join(' ');
}

/** Sends one step. If another phone got there first, nothing is done twice and the latest line is shown. */
async function send(name, body, message) {
  if (busy) return;
  busy = true;
  const buttons = document.querySelectorAll('button');
  buttons.forEach(b => b.setAttribute('aria-disabled', 'true'));
  try {
    const last = now;
    const reply = await step(token, name, { ...body, version: line.version });
    line = reply.line;
    $('said').textContent = `${reply.error ? 'The line had already moved on.' : message} ${progress()}`;
    show(nextStep(line, last?.to));
    if (!now) $('end').querySelector('h1').focus();
    else if (name === 'start') $('done').focus(); // the form that had the focus is gone
  } catch (e) {
    $('said').textContent = e.message;
  } finally {
    buttons.forEach(b => b.removeAttribute('aria-disabled'));
    busy = false;
  }
}

/** A second tap meant for the last child must not count for the next one. */
const answer = (id, action) => $(id).addEventListener('click', () => Date.now() - shownAt > 700 && action(now.roll));

answer('done', roll => send('receive', { roll, oldSweaterUsable: true }, `Roll ${roll} is done.`));
answer('torn', roll => send('receive', { roll, oldSweaterUsable: false }, `Roll ${roll} is done, with no old one to pass on. Line worked out again:`));
answer('absent', roll => send('skip', { roll }, `Roll ${roll} is skipped. Line worked out again:`));

$('start').addEventListener('submit', e => {
  e.preventDefault();
  const bought = {};
  for (const input of $('bought').querySelectorAll('input')) {
    const n = input.value === '' ? 0 : input.valueAsNumber;
    if (!Number.isInteger(n) || n < 0) {
      $('said').textContent = `Size ${input.name}: type a whole number, or 0 for none.`;
      return;
    }
    if (n) bought[input.name] = n;
  }
  if (!Object.keys(bought).length) {
    $('said').textContent = 'Type how many sweaters you have. You need at least one to start.';
    return;
  }
  send('start', { bought }, 'Line day has started.');
});

$('print').addEventListener('click', () => print());

$('share').addEventListener('click', async () => {
  try {
    if (navigator.share) {
      await navigator.share({ title: 'Ek Sweater: line day', url: location.href });
    } else {
      await navigator.clipboard.writeText(location.href);
      $('said').textContent = 'Link copied. Open it on the second phone.';
    }
  } catch (e) {
    if (e.name !== 'AbortError') $('said').textContent = 'The link could not be shared. Copy the address of this page instead.';
  }
});

addEventListener('hashchange', () => location.reload()); // a link to another line

try {
  if (!token) throw new Error('Open line day from your class list, after you tap Show what to buy.');
  ({ line } = await getLine(token));
  const planning = line.phase === 'PLANNING';
  $('said').textContent = planning ? '' : progress();
  if (planning) showStart();
  else show(nextStep(line, null));
} catch (e) {
  $('said').textContent = e.message;
}
