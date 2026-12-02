import { describe, it, expect, vi } from 'vitest';
import { render, screen, within, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import App from './App';

describe('the document workspace', () => {
  it('registers a new author and enters the real workspace', async () => {
    const account = { id: 30, displayName: 'New Author', email: 'new@example.com', role: 'AUTHOR' };
    const page = { items: [], page: 0, size: 8, totalElements: 0, totalPages: 0 };
    vi.stubGlobal('fetch', vi.fn(async (path, options) => ({ ok: true, json: async () => {
      if (path.endsWith('/csrf')) return { headerName: 'X-XSRF-TOKEN', token: 'token' };
      if (path.endsWith('/auth/register') || path.endsWith('/me')) return account;
      if (path.endsWith('/reviewers')) return [];
      return page;
    } })));
    const user = userEvent.setup();
    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Create an account' }));
    await user.type(screen.getByLabelText('Your name'), 'New Author');
    await user.type(screen.getByLabelText('Email address'), 'new@example.com');
    await user.type(screen.getByLabelText('Password', { exact: true }), 'New-account-password!');
    await user.type(screen.getByLabelText('Confirm password'), 'does-not-match');
    expect(screen.getByRole('button', { name: 'Create account', exact: true })).toBeDisabled();
    await user.clear(screen.getByLabelText('Confirm password'));
    await user.type(screen.getByLabelText('Confirm password'), 'New-account-password!');
    await user.click(screen.getByRole('button', { name: 'Create account', exact: true }));
    await screen.findByRole('heading', { name: /^Document workspace/ });
    expect(screen.getByText('Connected to API')).toBeInTheDocument();
    expect(localStorage.length).toBe(0);
    vi.unstubAllGlobals();
  });
  it('lets an author create and submit a draft, then a reviewer approve it', async () => {
    const user = userEvent.setup();
    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Explore the demo' }));
    await screen.findByRole('button', { name: /^New employee onboarding playbook/ });
    await user.click(screen.getByRole('button', { name: 'New document' }));
    const editor = screen.getByRole('dialog');
    await user.type(within(editor).getByLabelText('Document title'), 'Frontend approval walkthrough');
    await user.type(within(editor).getByLabelText('Content'), 'Review this proposal.');
    await user.click(within(editor).getByRole('button', { name: 'Create draft' }));
    await screen.findByRole('button', { name: /^Frontend approval walkthrough/ });
    await user.selectOptions(await screen.findByLabelText('Assign a reviewer'), '2');
    await user.click(screen.getByRole('button', { name: 'Send for review' }));
    await screen.findByRole('heading', { name: 'In good hands' });
    await user.selectOptions(screen.getByLabelText('Demo role'), 'REVIEWER');
    await user.click(await screen.findByRole('button', { name: /^Frontend approval walkthrough/ }));
    await user.click(await screen.findByRole('button', { name: 'Approve', exact: true }));
    await user.click(screen.getByRole('button', { name: 'Confirm approval' }));
    await screen.findByRole('heading', { name: 'Approved and ready to go.' });
    expect(screen.queryByRole('button', { name: 'Approve', exact: true })).not.toBeInTheDocument();
    expect(screen.getAllByText('Sent for review').length).toBeGreaterThan(0);
  });

  it('requires a rejection reason and records it in history', async () => {
    const user = userEvent.setup();
    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Explore the demo' }));
    await user.selectOptions(screen.getByLabelText('Demo role'), 'REVIEWER');
    await user.click(await screen.findByRole('button', { name: /^Vendor security assessment/ }));
    await user.click(await screen.findByRole('button', { name: 'Reject', exact: true }));
    expect(screen.getByRole('button', { name: 'Confirm rejection' })).toBeDisabled();
    await user.type(screen.getByLabelText('Reason for rejection'), 'Include the vendor retention policy.');
    await user.click(screen.getByRole('button', { name: 'Confirm rejection' }));
    await screen.findByRole('heading', { name: 'Review closed with a rejection.' });
    expect(screen.getByText('Include the vendor retention policy.')).toBeInTheDocument();
  });

  it('shows backend connection failures without storing credentials', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('offline')));
    const user = userEvent.setup();
    render(<App />);
    await user.type(screen.getByLabelText('Email address'), 'author@example.com');
    await user.type(screen.getByLabelText('Password'), 'a-secret-password');
    await user.click(screen.getByRole('button', { name: 'Sign in to workspace' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Cannot reach the API');
    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);
    vi.unstubAllGlobals();
  });

  it('filters loaded titles and explains empty search results', async () => {
    const user = userEvent.setup();
    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Explore the demo' }));
    await screen.findByRole('button', { name: /^New employee onboarding playbook/ });
    await user.type(screen.getByLabelText('Search loaded documents'), 'not-present-anywhere');
    expect(screen.getByRole('heading', { name: 'No matching titles' })).toBeInTheDocument();
    expect(screen.getByText('Try another title. Search covers this page.')).toBeInTheDocument();
  });
});
