import { describe, it, expect, vi, afterEach } from 'vitest';
import { createLiveClient, registerAccount } from './api';

afterEach(() => vi.unstubAllGlobals());
describe('the live API client', () => {
  it('registers without Basic credentials and preserves a useful duplicate-email message', async () => {
    const fetch = vi.fn()
      .mockResolvedValueOnce({ ok: true, json: async () => ({ headerName: 'X-XSRF-TOKEN', token: 'token' }) })
      .mockResolvedValueOnce({ ok: false, status: 409, json: async () => ({ code: 'EMAIL_ALREADY_REGISTERED', detail: 'An account with this email already exists. Sign in instead.' }) });
    vi.stubGlobal('fetch', fetch);
    await expect(registerAccount({ displayName: 'Avery', email: 'avery@example.com', password: 'New-account-password!' }))
      .rejects.toMatchObject({ code: 'EMAIL_ALREADY_REGISTERED', message: expect.stringContaining('Sign in instead') });
    expect(fetch.mock.calls[1][0]).toBe('/api/v1/auth/register');
    expect(fetch.mock.calls[1][1].headers).not.toHaveProperty('Authorization');
  });
  it('bootstraps CSRF, preserves same-origin cookies, and sends a versioned mutation', async () => {
    const fetch = vi.fn()
      .mockResolvedValueOnce({ ok: true, json: async () => ({ headerName: 'X-XSRF-TOKEN', token: 'test-token' }) })
      .mockResolvedValueOnce({ ok: true, json: async () => ({ id: 4, version: 2 }) });
    vi.stubGlobal('fetch', fetch);
    await createLiveClient('author@example.com', 'secret').submit(4, { reviewerId: 2, version: 1 });
    expect(fetch.mock.calls[0][0]).toBe('/api/v1/csrf');
    expect(fetch.mock.calls[1][1]).toMatchObject({ method: 'POST', credentials: 'same-origin',
      headers: { 'X-XSRF-TOKEN': 'test-token' }, body: '{"reviewerId":2,"version":1}' });
  });

  it('turns version conflicts into a reload instruction rather than retrying', async () => {
    const fetch = vi.fn().mockResolvedValue({ ok: false, status: 409, json: async () => ({ code: 'VERSION_CONFLICT' }) });
    vi.stubGlobal('fetch', fetch);
    await expect(createLiveClient('author@example.com', 'secret').get(1)).rejects.toMatchObject({ status: 409, message: expect.stringContaining('Reload') });
    expect(fetch).toHaveBeenCalledTimes(1);
  });
});
