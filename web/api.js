const API = 'https://j9y4zbc9of.execute-api.ap-southeast-2.amazonaws.com';

async function call(method, path, body) {
  let reply;
  try {
    reply = await fetch(API + path, {
      method,
      headers: body && { 'content-type': 'application/json' },
      body: body && JSON.stringify(body),
      signal: AbortSignal.timeout(15000),
    });
  } catch {
    throw new Error('Could not reach the planner. Check your internet, then tap again.');
  }
  if (reply.status === 204) return {};
  const data = await reply.json().catch(() => ({}));
  if (!data.line) {
    const message = data.error ?? 'The planner is busy. Wait a moment, then tap again.';
    throw Object.assign(new Error(message), { status: reply.status });
  }
  return data;
}

export const createLine = (children, budget) => call('POST', '/lines', { children, budget });
export const getLine = token => call('GET', `/lines/${token}`);
/** A step is start, receive or skip. An out-of-date step changes nothing and returns { error, line } with the latest line. */
export const step = (token, name, body) => call('POST', `/lines/${token}/${name}`, body);
export const deleteLine = token => call('DELETE', `/lines/${token}`);

/** Starts the API before the first tap. There is no such line, so it answers 404. */
export const wake = () => call('GET', '/lines/wake').catch(() => {});
