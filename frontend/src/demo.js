import { ApiError } from './api';

export function createDemoClient() {
  const author = { id: 1, displayName: 'Avery Morgan', email: 'avery@example.com', role: 'AUTHOR' };
  const reviewer = { id: 2, displayName: 'Jordan Lee', email: 'jordan@example.com', role: 'REVIEWER' };
  let user = author;
  let nextId = 107;
  const now = Date.now();
  const ago = hours => new Date(now - hours * 3600000).toISOString();
  const records = [
    ['New employee onboarding playbook', 'DRAFT', 'A consistent start for every new teammate.\n\nWeek one\nIntroduce the team, set up essential accounts, and pair each new colleague with a buddy.\n\nFirst 30 days\nAgree on learning goals and schedule a check-in with the team lead.'],
    ['Vendor security assessment', 'IN_REVIEW', 'Our vendor assessment sets a shared standard for handling company data.\n\nBefore onboarding\nConfirm data retention, access controls, and incident response commitments.\n\nReview cadence\nRepeat the assessment annually and whenever the scope of data access changes.'],
    ['Remote work guidelines', 'IN_REVIEW', 'These guidelines support thoughtful, flexible work across locations.\n\nAvailability\nShare working hours with your team and keep your calendar up to date.\n\nCommunication\nDocument decisions so colleagues can contribute asynchronously.'],
    ['Expense reimbursement policy', 'APPROVED', 'Submit itemized receipts within 30 days of an eligible business expense.\n\nTravel\nAgree on travel budgets with your manager before booking.\n\nReimbursement\nFinance processes approved claims in the next payment cycle.'],
    ['Brand guidelines update', 'DRAFT', 'A practical reference for consistent written communication.\n\nOur voice\nBe clear, helpful, and direct. Use familiar words and write for the reader.\n\nBefore publishing\nCheck names, facts, accessibility, and links.'],
    ['Annual leave policy', 'REJECTED', 'A proposal to clarify the annual leave request process.\n\nRequesting leave\nDiscuss planned time away with your team and submit a request at least two weeks in advance.'],
  ].map(([title, status, content], index) => {
    const createdAt = ago(index * 17 + 3);
    const submittedAt = status === 'DRAFT' ? null : ago(index * 17 + 2);
    const decidedAt = ['APPROVED', 'REJECTED'].includes(status) ? ago(index * 17 + 1) : null;
    return { id: 101 + index, title, content, status, ownerId: 1, reviewerId: status === 'DRAFT' ? null : 2,
      version: decidedAt ? 2 : submittedAt ? 1 : 0, createdAt, updatedAt: decidedAt || submittedAt || createdAt, submittedAt, decidedAt };
  });
  const history = Object.fromEntries(records.map(doc => [doc.id, [
    ...(doc.submittedAt ? [{ id: doc.id * 10, actorId: 1, action: 'SUBMITTED', fromStatus: 'DRAFT', toStatus: 'IN_REVIEW', createdAt: doc.submittedAt, comment: null }] : []),
    ...(doc.decidedAt ? [{ id: doc.id * 10 + 1, actorId: 2, action: doc.status, fromStatus: 'IN_REVIEW', toStatus: doc.status, createdAt: doc.decidedAt,
      comment: doc.status === 'APPROVED' ? 'Clear and ready to share with the team.' : 'Please clarify how unused leave carries into the next year.' }] : []),
  ]]));
  const copy = value => structuredClone(value);
  const visible = doc => doc.ownerId === user.id || doc.reviewerId === user.id;
  const get = id => {
    const doc = records.find(doc => doc.id === Number(id) && visible(doc));
    if (!doc) throw new ApiError('Document not found.', 404);
    return doc;
  };
  const check = (doc, version, role, state) => {
    if (user.role !== role) throw new ApiError('You cannot perform this action.', 403);
    if (doc.version !== version || doc.status !== state) throw new ApiError('Document changed. Reload before continuing.', 409);
  };
  const pageOf = (items, page, size) => ({ items: copy(items.slice(page * size, (page + 1) * size)), page, size, totalElements: items.length, totalPages: Math.ceil(items.length / size) });
  return {
    setRole: role => { user = role === 'AUTHOR' ? author : reviewer; return copy(user); },
    me: async () => copy(user),
    list: async (status = '', page = 0, size = 8) => pageOf(records.filter(doc => visible(doc) && (!status || doc.status === status))
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id - a.id), page, size),
    get: async id => copy(get(id)),
    history: async id => { get(id); return pageOf(history[id] || [], 0, 100); },
    reviewers: async () => [{ id: 2, displayName: reviewer.displayName, email: reviewer.email }],
    create: async body => {
      if (user.role !== 'AUTHOR') throw new ApiError('Only authors can create drafts.', 403);
      const time = new Date().toISOString();
      const doc = { ...body, id: nextId++, ownerId: user.id, reviewerId: null, status: 'DRAFT', version: 0,
        createdAt: time, updatedAt: time, submittedAt: null, decidedAt: null };
      records.push(doc); history[doc.id] = []; return copy(doc);
    },
    update: async (id, body) => {
      const doc = get(id); check(doc, body.version, 'AUTHOR', 'DRAFT');
      if (doc.ownerId !== user.id) throw new ApiError('Only the owner can edit.', 403);
      Object.assign(doc, { title: body.title, content: body.content, version: doc.version + 1, updatedAt: new Date().toISOString() });
      return copy(doc);
    },
    submit: async (id, body) => {
      const doc = get(id); check(doc, body.version, 'AUTHOR', 'DRAFT');
      if (body.reviewerId !== 2 || doc.ownerId !== user.id) throw new ApiError('Choose a valid reviewer.', 400);
      const time = new Date().toISOString();
      Object.assign(doc, { reviewerId: 2, status: 'IN_REVIEW', version: doc.version + 1, submittedAt: time, updatedAt: time });
      history[id].push({ id: Date.now(), actorId: user.id, action: 'SUBMITTED', fromStatus: 'DRAFT', toStatus: 'IN_REVIEW', comment: null, createdAt: time });
      return copy(doc);
    },
    decide: async (id, body) => {
      const doc = get(id); check(doc, body.version, 'REVIEWER', 'IN_REVIEW');
      if (doc.reviewerId !== user.id) throw new ApiError('Only the assigned reviewer can decide.', 403);
      if (!['APPROVED', 'REJECTED'].includes(body.decision)) throw new ApiError('Choose a decision.', 400);
      if (body.decision === 'REJECTED' && !body.comment?.trim()) throw new ApiError('Please give a reason for rejection.', 400);
      const time = new Date().toISOString();
      Object.assign(doc, { status: body.decision, version: doc.version + 1, decidedAt: time, updatedAt: time });
      history[id].push({ id: Date.now(), actorId: user.id, action: body.decision, fromStatus: 'IN_REVIEW', toStatus: body.decision, comment: body.comment?.trim() || null, createdAt: time });
      return copy(doc);
    },
  };
}
