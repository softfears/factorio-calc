import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, request } from './http';

const answer = (status: number, body: string, type = 'application/problem+json') =>
  vi.stubGlobal('fetch', () => Promise.resolve(new Response(body, { status, headers: { 'content-type': type } })));

const errorOf = async () => {
  try {
    await request('/anything');
  } catch (error) {
    return error as ApiError;
  }
  throw new Error('The request should have failed.');
};

describe('requests', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('passes on what the server says', async () => {
    answer(503, JSON.stringify({ detail: 'Kolejka jest pełna.' }));
    expect(await errorOf()).toMatchObject({ status: 503, message: 'Kolejka jest pełna.', violations: [] });
  });

  it('explains an answer of the proxy, which is no JSON', async () => {
    answer(413, '<html>Request Entity Too Large</html>', 'text/html');
    expect((await errorOf()).message).toBe('Te dane są za duże, żeby serwer je przyjął.');
  });

  it('survives a problem that was cut short', async () => {
    answer(500, '{"detail": "Bł');
    expect(await errorOf()).toMatchObject({ status: 500, message: 'Serwer obliczeń nie odpowiada poprawnie.' });
  });

  it('tells a lost connection from a refusal, and leaves cancelling alone', async () => {
    vi.stubGlobal('fetch', () => Promise.reject(new TypeError('Failed to fetch')));
    expect((await errorOf()).status).toBe(0);
    vi.stubGlobal('fetch', () => Promise.reject(new DOMException('Aborted', 'AbortError')));
    expect(await errorOf()).not.toBeInstanceOf(ApiError);
  });
});
