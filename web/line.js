/** Who receives what, in order, from the planner's reply. */
export function handovers({ children, plan }) {
  const byRoll = new Map(children.map(c => [c.roll, c]));
  return plan.chains.flatMap(({ rolls }) => rolls.map((roll, i) => {
    const { have, need, reusable } = byRoll.get(roll);
    return { roll, gets: need, gives: reusable ? have : null, to: rolls[i + 1] ?? null };
  }));
}

export const say = ({ roll, gets, gives, to }) =>
  `Roll ${roll} gets the ${gets}.` + (to ? ` Their ${gives} goes to Roll ${to}.` : '');
// ---- Line day ----

/**
 * Calls the child the last sweater was taken back for, so the teacher holds as few as possible.
 * The planner may swap sweaters of one size between children, which changes nothing for them.
 */
export function nextStep(line, roll) {
  const all = handovers(line);
  return all.find(h => h.roll === roll && line.inHand[h.gets]) ?? all[0] ?? null;
}

/** Children marked absent whose size the teacher is holding. They are not in the plan. */
export const late = ({ children, status, inHand }) => children
  .filter(c => status[c.roll] === 'SKIPPED' && inHand[c.need])
  .map(c => ({ roll: c.roll, gets: c.need, gives: c.reusable ? c.have : null, to: null }));

/**
 * What the teacher says, in English and Hindi. A child who had no sweater must get the same words
 * as a child whose old sweater nobody needs, because other children can see this screen.
 */
export const instruction = ({ roll, gets, gives, to }) => ({
  en: [
    `Roll ${roll} gets the ${gets}.`,
    to ? `Then take back their ${gives} for Roll ${to}.` : 'Keep any old one as a spare.',
  ],
  hi: [
    `रोल ${roll} को ${gets} नंबर का स्वेटर दें।`,
    to ? `फिर उनका पुराना ${gives} लें। वह रोल ${to} के लिए है।` : 'अगर वे पुराना स्वेटर दें, तो उसे अलग रखें।',
  ],
});

/**
 * One slip for each child still to be served, in roll order. It must not say what to hand over:
 * with few sweaters, every child with nothing to hand over is a child who had none.
 */
export const slips = line => handovers(line)
  .map(({ roll, gets }) => ({ roll, size: gets }))
  .sort((a, b) => a.roll.localeCompare(b.roll, 'en', { numeric: true }));
