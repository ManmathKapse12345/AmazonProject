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
