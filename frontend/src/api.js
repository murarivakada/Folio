export class ApiError extends Error {
  constructor(message, status = 0, code = '', errors = []) {
    super(message);
    this.status = status;
    this.code = code;
    this.errors = errors;
  }
}

export function createLiveClient(email, password) {
  // Credentials live only in this closure. Never persist them in storage or a URL.
  const authorization = `Basic ${btoa(String.fromCharCode(...new TextEncoder().encode(`${email}:${password}`)))}`;
  return createClient(authorization);
}

export function registerAccount(details) {
  return createClient(null).register(details);
}

function createClient(authorization) {
  async function request(path, { method = 'GET', body } = {}) {
    const headers = { Accept: 'application/json', ...(authorization ? { Authorization: authorization } : {}) };
    try {
      if (body !== undefined) {
        const bootstrap = await fetch('/api/v1/csrf', { credentials: 'same-origin', cache: 'no-store' });
        if (!bootstrap.ok) throw new ApiError('Unable to prepare a secure request. Please try again.', bootstrap.status);
        const csrf = await bootstrap.json();
        headers[csrf.headerName] = csrf.token;
        headers['Content-Type'] = 'application/json';
      }
      const response = await fetch(`/api/v1${path}`, {
        method, headers, credentials: 'same-origin', cache: 'no-store',
        ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) {
        const message = response.status === 401 ? 'Your credentials were not accepted. Please sign in again.'
          : response.status === 409 && data.code !== 'EMAIL_ALREADY_REGISTERED' ? 'This document has changed. Reload it to see the latest version before continuing.'
            : data.detail || 'The request could not be completed. Please try again.';
        throw new ApiError(message, response.status, data.code, data.errors);
      }
      return data;
    } catch (error) {
      if (error instanceof ApiError) throw error;
      throw new ApiError('Cannot reach the API. Start the Spring Boot server, or explore the demo workspace.');
    }
  }
  return {
    register: body => request('/auth/register', { method: 'POST', body }),
    me: () => request('/me'),
    list: (status = '', page = 0, size = 8) => request(`/documents?${new URLSearchParams({ ...(status ? { status } : {}), page, size })}`),
    get: id => request(`/documents/${id}`),
    history: id => request(`/documents/${id}/history?size=100`),
    reviewers: () => request('/reviewers'),
    create: body => request('/documents', { method: 'POST', body }),
    update: (id, body) => request(`/documents/${id}`, { method: 'PUT', body }),
    submit: (id, body) => request(`/documents/${id}/submit`, { method: 'POST', body }),
    decide: (id, body) => request(`/documents/${id}/decision`, { method: 'POST', body }),
  };
}
