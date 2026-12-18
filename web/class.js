import { createLine, deleteLine, getLine, wake } from './api.js';
import { SIZES, add, careful, fits, nextRoll, parse, toSend } from './list.js';
import { drawn } from './sweater.js';

const $ = id => document.getElementById(id);
const STORE = 'ek-sweater-list';
const EMPTY = { children: [], sample: false, token: null };

let busy = false; // asking for a plan
let state = EMPTY;
try {
  state = JSON.parse(localStorage.getItem(STORE)) ?? EMPTY;
} catch {
  // private browsing, or a damaged copy: start with an empty list
}

function save(change) {
  state = { ...state, ...change };
  try {
    localStorage.setItem(STORE, JSON.stringify(state));
  } catch {
    $('said').textContent = 'This browser will not keep your list. Do not close this page until you finish.';
  }
}

const many = (n, one, more) => `${n} ${n === 1 ? one : more}`;
const about = c => {
  if (c.have === null) return `none or torn, needs ${c.need}`;
  return fits(c) ? `wears ${c.have}, fits` : `wears ${c.have}, needs ${c.need}`;
};

function make(tag, text, props) {
  return Object.assign(document.createElement(tag), { textContent: text, ...props });
}

// ---- The list ----

function show() {
  const { children, sample, token } = state;
  const none = children.filter(c => c.have === null).length;
  const small = toSend(children).length - none;
  $('today').hidden = !token;
  $('today').href = `day.html#${token}`; // after the #, so it is never sent to a web server
  $('listed').hidden = !children.length && !token; // an online copy must always be deletable
  $('sample').hidden = !sample;
  $('fill').hidden = children.length > 0;
  $('count').textContent = `${many(children.length, 'child', 'children')}: `
    + `${children.length - small - none} fit, ${small} too small, ${none} with none`;
  $('list').replaceChildren(...children.toReversed().map(c => {
    const row = document.createElement('li');
    const remove = make('button', 'Remove', { type: 'button', className: 'quiet' });
    remove.setAttribute('aria-label', `Remove Roll ${c.roll}`);
    remove.addEventListener('click', () => {
      change(state.children.filter(other => other.roll !== c.roll), `Roll ${c.roll} removed.`);
      $('count').focus();
    });
    row.append(make('strong', `Roll ${c.roll}`), make('span', about(c)), remove);
    return row;
  }));
}

/** The plan on screen is for the old list, so it goes away until the teacher asks again. */
function change(children, message, sample = state.sample && children.length > 0) {
  save({ children, sample });
  $('plan').hidden = true;
  $('status').textContent = state.token ? 'The list has changed. Tap Show what to buy to plan it again.' : '';
  $('said').textContent = message;
  show();
}

function tryTo(action) {
  try {
    action();
  } catch (e) {
    $('said').textContent = e.message;
  }
}

// ---- One child: two taps ----

function choice(value, label) {
  const tag = make('label', '', { className: value === 'none' ? 'wide' : '' });
  const radio = Object.assign(document.createElement('input'), { type: 'radio', name: 'now', value });
  radio.addEventListener('change', askFit);
  tag.append(radio, make('span', label));
  return tag;
}
$('now').append(...SIZES.map(size => choice(size, size)), choice('none', 'None, or torn'));

function askFit() {
  const now = $('child').elements.now.value;
  const have = now === 'none' ? null : Number(now);
  const answers = have === null
    ? SIZES.map(need => [need, need])
    : [[have, 'Fits'], [have + 2, '1 size small'], [have + 4, '2 sizes small'], [have + 6, '3 sizes small']]
      .filter(([need]) => !now || SIZES.includes(need)); // before a size is picked, all four show greyed out
  $('fit').disabled = !now;
  $('fit').className = have === null ? 'sizes' : '';
  $('fit').firstElementChild.textContent = have === null ? 'Which size would fit them?' : 'How does it fit?';
  $('fit').replaceChildren($('fit').firstElementChild, ...answers.map(([need, label]) => {
    const button = make('button', label, { type: 'button' });
    button.addEventListener('click', () => tryTo(() => addOne(have, need)));
    return button;
  }));
}

function resetChild(roll) {
  $('child').reset();
  $('roll').value = roll;
  askFit();
  $('fit').disabled = true;
}

function addOne(have, need) {
  const children = add(state.children, [{ roll: $('roll').value, have, need }]);
  const added = children.at(-1);
  change(children, `Roll ${added.roll} added: ${about(added)}.`);
  resetChild(nextRoll(children, added.roll));
  $('now').querySelector('input').focus({ preventScroll: true });
}

$('child').addEventListener('submit', e => {
  e.preventDefault();
  $('now').querySelector('input').focus();
});

// ---- Many children ----

function addRows(text, sample) {
  const rows = parse(text);
  const children = add(state.children, rows);
  change(children, `${many(rows.length, 'child', 'children')} added.`, sample);
  resetChild(nextRoll(children, rows.at(-1).roll.trim()));
}

$('paste').addEventListener('click', () => tryTo(() => {
  addRows($('rows').value);
  $('rows').value = '';
}));

$('fill').addEventListener('click', async () => {
  const reply = await fetch('sample-school.csv').catch(() => null);
  if (!reply?.ok) {
    $('said').textContent = 'Could not load the made-up school. Check your internet, then tap again.';
    return;
  }
  const text = await reply.text();
  tryTo(() => addRows(text, true));
});

$('delete').addEventListener('click', async () => {
  if (busy) {
    $('said').textContent = 'Wait for the plan to finish, then tap again.';
    return;
  }
  if (!confirm('Delete this list from this phone and online? This cannot be undone.')) return;
  try {
    if (state.token) await deleteLine(state.token);
  } catch {
    $('said').textContent = 'Nothing was deleted, because the online copy could not be reached. Check your internet, then tap again.';
    return;
  }
  save({ token: null });
  change([], 'The list is deleted.');
  resetChild('1');
  $('roll').focus();
});

// ---- What to buy ----

function chain({ startSize, rolls }) {
  const children = new Map(state.children.map(c => [c.roll, c]));
  const figure = make('figure', '', { className: 'chain' });
  const line = document.createElement('ol');
  line.append(...rolls.map(roll => {
    const { need } = children.get(roll);
    const item = document.createElement('li');
    item.innerHTML = drawn(need, 5);
    item.append(make('span', `Roll ${roll}`), make('span', ` gets the ${need}`, { className: 'unseen' }));
    return item;
  }));
  figure.append(make('figcaption', `A new ${startSize} reaches ${many(rolls.length, 'child', 'children')}`), line);
  return figure;
}

function showPlan({ buy, chains, fitted, hadNone }, sent, budget) {
  const none = sent.filter(c => c.have === null).length;
  const rule = careful(sent, budget);
  $('status').textContent = [
    `Buy ${many(buy.length, 'sweater', 'sweaters')}. ${many(fitted, 'child gets', 'children get')} one that fits${hadNone ? `, and ${hadNone} of them had none` : ''}.`,
    none > hadNone && `${many(none - hadNone, 'child', 'children')} with none will still be waiting.`,
    buy.length < budget && `You do not need the other ${budget - buy.length}.`,
  ].filter(Boolean).join(' ');

  $('shop').replaceChildren(...[...new Set(buy)].map(size => {
    const item = document.createElement('li');
    item.innerHTML = drawn(size, 6);
    item.append(make('strong', `${buy.filter(s => s === size).length} of size ${size}`));
    return item;
  }));
  $('chains').replaceChildren(...chains.map(chain));

  $('ours').textContent = fitted;
  $('oursNone').textContent = hadNone;
  $('theirs').textContent = rule.fitted;
  $('theirsNone').textContent = rule.hadNone;
  $('direct').textContent = Math.min(budget, sent.length);
  $('directNone').textContent = Math.min(budget, none);
  const reached = hadNone - rule.hadNone; // never below 0, because the planner puts these children first
  const more = fitted - rule.fitted;
  $('verdict').textContent = reached || more
    ? `Compared with careful planning by hand, this plan reaches ${reached ? many(reached, 'more child', 'more children') : 'as many children'}`
      + ` with no sweater and fits ${more ? `${Math.abs(more)} ${more > 0 ? 'more' : 'fewer'}` : 'as many'} in all.`
    : 'Careful planning by hand would do as well on this list. The app helps when someone is absent or a sweater is torn.';
  $('plan').hidden = false;
}

$('buy').addEventListener('submit', async e => {
  e.preventDefault();
  if (busy) return;
  const button = e.submitter ?? $('buy').querySelector('button');
  const sent = toSend(state.children);
  const budget = $('budget').valueAsNumber;
  $('plan').hidden = true;
  if (!state.children.length) {
    $('status').textContent = 'Your list is empty. Add at least one child first.';
    return;
  }
  if (!sent.length) {
    $('status').textContent = 'Every sweater in this list fits. There is nothing to buy.';
    return;
  }
  if (!Number.isInteger(budget) || budget < 1 || budget > 50) {
    $('status').textContent = 'Type how many sweaters you can buy, from 1 to 50.';
    return;
  }
  busy = true;
  button.setAttribute('aria-disabled', 'true');
  $('status').textContent = 'Working out what to buy.';
  const list = state.children;
  try {
    if (state.token) {
      const old = await getLine(state.token).catch(e => {
        if (e.status === 404) return null; // already gone
        throw e;
      });
      if (old?.line.phase === 'LINE_DAY'
          && !confirm('Line day has started. A new plan deletes its progress. Make a new plan?')) {
        $('status').textContent = 'Nothing changed. Your line day is still there.';
        return;
      }
      await deleteLine(state.token); // one online copy at a time, so Delete this list can remove it
      save({ token: null });
    }
    const { token, line } = await createLine(sent, budget);
    save({ token });
    show();
    if (state.children === list) showPlan(line.plan, sent, budget);
    else $('status').textContent = 'The list changed. Tap again for the new plan.';
  } catch (e) {
    $('status').textContent = e.message;
  } finally {
    button.removeAttribute('aria-disabled');
    busy = false;
  }
});

resetChild(state.children.length ? nextRoll(state.children, state.children.at(-1).roll) : '1');
show();
wake();
