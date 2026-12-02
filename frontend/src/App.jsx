import { useEffect, useRef, useState } from 'react';
import { FileText, LayoutDashboard, Inbox, BookOpen, Plus, Search, RefreshCw, Check, Clock3,
  CircleCheck, CircleX, Pencil, X, LogOut, ChevronLeft, ChevronRight, Layers, ShieldCheck, FlaskConical, Send, LoaderCircle } from 'lucide-react';
import { createLiveClient, registerAccount } from './api';
import { createDemoClient } from './demo';

const statuses = ['DRAFT', 'IN_REVIEW', 'APPROVED', 'REJECTED'];
const labels = { DRAFT: 'Draft', IN_REVIEW: 'In review', APPROVED: 'Approved', REJECTED: 'Rejected' };
const statusIcons = { DRAFT: Pencil, IN_REVIEW: Clock3, APPROVED: CircleCheck, REJECTED: CircleX };
const emptyPage = { items: [], page: 0, size: 8, totalElements: 0, totalPages: 0 };
const date = value => value ? new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', year: 'numeric' }).format(new Date(value)) : '—';
const timestamp = value => new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' }).format(new Date(value));

function Brand() {
  return <div className="brand"><span className="brand-mark"><Layers size={23} strokeWidth={2.2} /></span><span>folio<span className="brand-period">.</span></span></div>;
}

function Badge({ status }) {
  const Icon = statusIcons[status];
  return <span className={`badge ${status.toLowerCase()}`}><Icon size={13} />{labels[status]}</span>;
}

function ErrorMessage({ error, onReload }) {
  if (!error) return null;
  return <div className="error" role="alert"><div><strong>We couldn’t finish that.</strong><p>{error.message || error}</p>
    {error.errors?.length > 0 && <ul>{error.errors.map((item, i) => <li key={i}>{item.field}: {item.message}</li>)}</ul>}</div>
    {onReload && <button className="button small" onClick={onReload}>Reload</button>}</div>;
}

export default function App() {
  const [session, setSession] = useState(null);
  const [demo, setDemo] = useState(null);
  function explore() {
    const client = demo || createDemoClient();
    setDemo(client);
    setSession({ client, user: client.setRole('AUTHOR'), demo: true });
  }
  if (!session) return <Login onLogin={setSession} onDemo={explore} />;
  return <Workspace key={`${session.demo}-${session.user.id}`} session={session}
    onSignOut={() => setSession(null)} onRoleChange={role => setSession({ ...session, user: session.client.setRole(role) })} />;
}

function Login({ onLogin, onDemo }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [signUp, setSignUp] = useState(false);
  const [displayName, setDisplayName] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const [accountCreated, setAccountCreated] = useState(false);
  async function login(event) {
    event.preventDefault(); setBusy(true); setError(null);
    try {
      if (signUp) {
        if (password !== confirmation) throw new Error('Your passwords do not match.');
        if (new TextEncoder().encode(password).length > 72) throw new Error('Please use a password of at most 72 UTF-8 bytes.');
        await registerAccount({ displayName: displayName.trim(), email: email.trim(), password });
        setAccountCreated(true); setSignUp(false);
      }
      const client = createLiveClient(email.trim(), password);
      const user = await client.me();
      setPassword(''); setConfirmation(''); onLogin({ client, user, demo: false });
    } catch (failure) { setError(failure); } finally { setBusy(false); }
  }
  return <main className="login-layout">
    <section className="login-story"><Brand /><span className="eyebrow">DOCUMENT APPROVALS, SIMPLIFIED</span>
      <h1>Good ideas.<br />Clear decisions.</h1><p className="login-intro">Give every document a clear path from first draft to final approval.</p>
      <div className="story-flow">{[[Pencil, 'Make it a draft', 'Put your ideas into words.'], [Send, 'Bring in a reviewer', 'Keep feedback in one place.'], [CircleCheck, 'Move forward with clarity', 'Know what’s approved and why.']].map(([Icon, title, text]) =>
        <div key={title}><span><Icon size={20} /></span><div><h3>{title}</h3><p>{text}</p></div></div>)}</div>
      <div className="story-footer"><ShieldCheck size={17} /> One document. A complete decision trail.</div>
    </section>
    <section className="login-side"><div className="login-card"><span className="eyebrow">YOUR WORKSPACE</span><h2>{signUp ? 'Make room for your ideas' : 'Welcome to Folio'}</h2>
      <p>{signUp ? 'Create your account and start your first document.' : 'Sign in to create documents or review what’s next.'}</p>
      {accountCreated && <p className="signup-notice" role="status">Your account was created. Sign in below if you weren’t connected automatically.</p>}<ErrorMessage error={error} />
      <form onSubmit={login}>
        {signUp && <><label htmlFor="display-name">Your name</label><input id="display-name" autoComplete="name" placeholder="Your full name" value={displayName} maxLength={100} onChange={e => setDisplayName(e.target.value)} required disabled={busy} /></>}
        <label htmlFor="email">Email address</label><input id="email" type="email" autoComplete="username" placeholder="you@company.com" value={email} maxLength={254} onChange={e => setEmail(e.target.value)} required disabled={busy} />
        <label htmlFor="password">Password</label><input id="password" type="password" autoComplete={signUp ? 'new-password' : 'current-password'} placeholder={signUp ? 'At least 12 characters' : 'Your password'} value={password} minLength={signUp ? 12 : undefined} maxLength={signUp ? 72 : undefined} onChange={e => setPassword(e.target.value)} required disabled={busy} />
        {signUp && <><label htmlFor="confirm-password">Confirm password</label><input id="confirm-password" type="password" autoComplete="new-password" value={confirmation} onChange={e => setConfirmation(e.target.value)} required disabled={busy} /><p className="signup-role">Your account starts as an author. Reviewer access is assigned separately.</p></>}
        <button className="button primary full" disabled={busy || (signUp && (!displayName.trim() || password !== confirmation))}>{busy ? <><LoaderCircle className="spin" size={17} />{signUp ? 'Creating account…' : 'Signing in…'}</> : signUp ? 'Create account' : 'Sign in to workspace'}</button></form>
      <p className="signup-toggle">{signUp ? 'Already have an account?' : 'New to Folio?'} <button type="button" disabled={busy} onClick={() => { setSignUp(!signUp); setPassword(''); setConfirmation(''); setError(null); setAccountCreated(false); }}>{signUp ? 'Sign in' : 'Create an account'}</button></p>
      <div className="divider"><span>Just taking a look?</span></div><button className="button full demo-button" onClick={onDemo} disabled={busy}><FlaskConical size={17} />Explore the demo</button>
      <p className="fine-print">Try both author and reviewer roles with sample documents. No account or database connection needed.</p>
    </div><p className="login-bottom">Thoughtful reviews. Confident decisions.</p></section>
  </main>;
}

function Workspace({ session, onSignOut, onRoleChange }) {
  const { user, client } = session;
  const [filter, setFilter] = useState('');
  const [page, setPage] = useState(0);
  const [query, setQuery] = useState('');
  const [data, setData] = useState(emptyPage);
  const [counts, setCounts] = useState({});
  const [selectedId, setSelectedId] = useState(null);
  const [document, setDocument] = useState(null);
  const [history, setHistory] = useState([]);
  const [reviewers, setReviewers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [detailLoading, setDetailLoading] = useState(false);
  const [revision, setRevision] = useState(0);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [editor, setEditor] = useState(null);
  const [guide, setGuide] = useState(false);
  const [toast, setToast] = useState('');

  useEffect(() => {
    let active = true;
    setLoading(true); setError(null);
    Promise.all([client.list(filter, page), ...statuses.map(status => client.list(status, 0, 1))])
      .then(([list, ...totals]) => {
        if (!active) return;
        setData(list); setCounts(Object.fromEntries(statuses.map((status, i) => [status, totals[i].totalElements])));
        if (page > 0 && list.items.length === 0) { setPage(page - 1); return; }
        setSelectedId(current => current ?? list.items[0]?.id ?? null);
      }).catch(failure => { if (active) setError(failure); }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [client, filter, page, revision]);

  useEffect(() => {
    let active = true;
    if (user.role === 'AUTHOR') client.reviewers().then(value => { if (active) setReviewers(value); })
      .catch(failure => { if (active) setError(failure); });
    return () => { active = false; };
  }, [client, user.role, revision]);

  useEffect(() => {
    let active = true;
    if (selectedId === null) { setDocument(null); setHistory([]); return; }
    setDetailLoading(true); setDocument(null);
    Promise.all([client.get(selectedId), client.history(selectedId)])
      .then(([doc, trail]) => { if (active) { setDocument(doc); setHistory(trail.items); } })
      .catch(failure => { if (active) setError(failure); }).finally(() => { if (active) setDetailLoading(false); });
    return () => { active = false; };
  }, [client, selectedId, revision]);

  useEffect(() => { if (!toast) return; const timer = setTimeout(() => setToast(''), 4500); return () => clearTimeout(timer); }, [toast]);
  function changeFilter(value) { setFilter(value); setPage(0); setQuery(''); setSelectedId(null); }
  async function mutate(operation, message) {
    if (busy) return;
    setBusy(true); setError(null);
    try {
      const updated = await operation();
      setSelectedId(updated.id); setRevision(value => value + 1); setToast(message);
      return updated;
    } catch (failure) { setError(failure); throw failure; } finally { setBusy(false); }
  }
  const total = statuses.reduce((sum, status) => sum + (counts[status] || 0), 0);
  const rows = data.items.filter(doc => doc.title.toLowerCase().includes(query.toLowerCase()));
  return <div className="app-shell">
    <aside className="sidebar"><Brand /><div className="workspace-label"><span className="workspace-icon">W</span><div>Team workspace<small>Document approvals</small></div></div>
      <span className="nav-label">WORKSPACE</span><nav aria-label="Workspace navigation">
        <button className={!filter ? 'nav-item active' : 'nav-item'} onClick={() => changeFilter('')}><LayoutDashboard size={18} />All documents<span>{total}</span></button>
        <button className={filter === 'IN_REVIEW' ? 'nav-item active' : 'nav-item'} onClick={() => changeFilter('IN_REVIEW')}><Inbox size={18} />{user.role === 'REVIEWER' ? 'Your review queue' : 'In review'}<span>{counts.IN_REVIEW || 0}</span></button>
        {user.role === 'AUTHOR' && <button className={filter === 'DRAFT' ? 'nav-item active' : 'nav-item'} onClick={() => changeFilter('DRAFT')}><Pencil size={18} />My drafts<span>{counts.DRAFT || 0}</span></button>}
        <button className="nav-item" onClick={() => setGuide(true)}><BookOpen size={18} />How it works</button>
      </nav><div className="sidebar-note"><span className="note-icon"><ShieldCheck size={22} /></span><h3>A little clarity goes a long way.</h3><p>Every review decision stays with its document.</p><button onClick={() => setGuide(true)}>See the approval flow</button></div>
      <div className="sidebar-footer"><span className="avatar">{user.displayName.slice(0, 1)}</span><div><strong>{user.displayName}</strong><small>{user.role === 'AUTHOR' ? 'Document author' : 'Document reviewer'}</small></div><button className="icon-button" aria-label="Sign out" title="Sign out" onClick={onSignOut}><LogOut size={17} /></button></div>
    </aside>
    <div className="main-shell"><header className="topbar"><div><span className="breadcrumb">Workspace</span><span className="breadcrumb-separator">/</span><strong>Documents</strong></div><div className="topbar-right"><span className={`connection ${session.demo ? 'demo' : ''}`}>{session.demo ? <FlaskConical size={14} /> : <ShieldCheck size={14} />}{session.demo ? 'Demo workspace' : 'Connected to API'}</span><span className="avatar small-avatar">{user.displayName.slice(0, 1)}</span><button className="icon-button" aria-label="Leave workspace" title="Sign out" onClick={onSignOut}><LogOut size={17} /></button></div></header>
      <main className="workspace-main">
        {session.demo && <div className="demo-banner"><div><FlaskConical size={17} /><span><strong>You’re exploring the demo.</strong> Changes last for this visit only.</span></div><label>View as<select aria-label="Demo role" value={user.role} onChange={e => onRoleChange(e.target.value)} disabled={busy}><option value="AUTHOR">Author</option><option value="REVIEWER">Reviewer</option></select></label></div>}
        <div className="page-heading"><div><span className="eyebrow">A PLACE FOR CLEAR DECISIONS</span><h1>{user.role === 'REVIEWER' ? 'Your review workspace' : 'Document workspace'}<span className="heading-dot">.</span></h1><p>{user.role === 'REVIEWER' ? 'A thoughtful second look makes all the difference.' : 'From a first draft to a final yes. Keep every step in view.'}</p></div>
          {user.role === 'AUTHOR' && <button className="button primary" onClick={() => setEditor({})}><Plus size={18} />New document</button>}</div>
        <section className="stats" aria-label="Document summary">{statuses.map(status => {
          const Icon = statusIcons[status];
          return <button key={status} className={`stat ${filter === status ? 'stat-selected' : ''}`} onClick={() => changeFilter(status)}>
            <span className={`stat-icon ${status.toLowerCase()}`}><Icon size={19} /></span><span><span className="stat-label">{labels[status]}</span><strong>{loading && !Object.keys(counts).length ? '—' : counts[status] || 0}</strong></span>
            <small>{({ DRAFT: 'Ideas taking shape', IN_REVIEW: 'Ready for a second look', APPROVED: 'Good to go', REJECTED: 'Review completed' })[status]}</small></button>;
        })}</section>
        <ErrorMessage error={error} onReload={() => setRevision(value => value + 1)} />
        <div className="content-grid"><section className="documents-panel"><div className="panel-heading"><div><h2>Your documents</h2><p>{user.role === 'AUTHOR' ? 'Everything you’re moving forward.' : 'Documents assigned to you.'}</p></div><button className="icon-button" aria-label="Refresh documents" disabled={loading || busy} onClick={() => setRevision(value => value + 1)}><RefreshCw size={17} className={loading ? 'spin' : ''} /></button></div>
          <div className="list-toolbar"><div className="tabs" aria-label="Filter by status">{['', ...statuses].map(status => <button key={status} className={filter === status ? 'tab selected' : 'tab'} onClick={() => changeFilter(status)} aria-pressed={filter === status}>{status ? labels[status] : 'All'}</button>)}</div><label className="search"><Search size={16} /><input aria-label="Search loaded documents" placeholder="Search this page…" value={query} onChange={e => setQuery(e.target.value)} /></label></div>
          <div className="table-wrap"><table><thead><tr><th>Document name</th><th>Status</th><th>Updated</th><th><span className="sr-only">Open</span></th></tr></thead><tbody>
            {loading ? <tr><td colSpan={4}><div className="empty"><LoaderCircle className="spin" size={25} /><p>Getting your documents…</p></div></td></tr> : rows.length === 0 ? <tr><td colSpan={4}><div className="empty"><FileText size={30} /><h3>{query ? 'No matching titles' : 'A clear space for what’s next'}</h3><p>{query ? 'Try another title. Search covers this page.' : user.role === 'AUTHOR' ? 'Create a draft or choose another status.' : 'Documents will appear here when an author assigns you a review.'}</p>{user.role === 'AUTHOR' && !query && <button className="button small" onClick={() => setEditor({})}><Plus size={16} />Create a document</button>}</div></td></tr> : rows.map(doc => <tr key={doc.id} className={selectedId === doc.id ? 'document-row chosen' : 'document-row'}><td><button className="document-link" onClick={() => setSelectedId(doc.id)} aria-pressed={selectedId === doc.id}><span className={`file-icon ${doc.status.toLowerCase()}`}><FileText size={20} /></span><span><strong>{doc.title}</strong><small>DOC-{doc.id} <span>·</span> Version {doc.version}</small></span></button></td><td><Badge status={doc.status} /></td><td className="date-cell">{date(doc.updatedAt)}</td><td><button className="icon-button" aria-label={`Open ${doc.title}`} onClick={() => setSelectedId(doc.id)}><ChevronRight size={17} /></button></td></tr>)}
          </tbody></table></div>
          <div className="pagination"><span>{query ? `${rows.length} matching on this page` : `${data.totalElements} ${data.totalElements === 1 ? 'document' : 'documents'}`}<span className="pagination-note">Only documents you can access</span></span><div><button className="icon-button" aria-label="Previous page" disabled={page === 0 || loading} onClick={() => { setPage(page - 1); setSelectedId(null); }}><ChevronLeft size={17} /></button><span>{data.totalPages ? page + 1 : 0} / {data.totalPages}</span><button className="icon-button" aria-label="Next page" disabled={loading || page + 1 >= data.totalPages} onClick={() => { setPage(page + 1); setSelectedId(null); }}><ChevronRight size={17} /></button></div></div>
        </section><DocumentDetail key={document ? `${document.id}-${document.version}` : 'empty'} document={document} history={history} user={user} reviewers={reviewers} loading={detailLoading} busy={busy}
          onEdit={() => setEditor(document)} onMutate={mutate} client={client} /></div>
        <footer className="workspace-footer"><span><ShieldCheck size={14} />Every decision has a history.</span><button onClick={() => setGuide(true)}>Understanding your workflow</button></footer>
      </main>
    </div>
    {editor && <Editor document={editor} onClose={() => setEditor(null)} onSave={async values => {
      const editing = !!editor.id;
      await mutate(() => editing ? client.update(editor.id, { ...values, version: editor.version }) : client.create(values), editing ? 'Draft updated.' : 'Your draft is ready.');
      setFilter(''); setPage(0); setEditor(null);
    }} />}
    {guide && <Guide onClose={() => setGuide(false)} />}
    {toast && <div className="toast" role="status"><CircleCheck size={18} />{toast}<button className="icon-button" aria-label="Dismiss notification" onClick={() => setToast('')}><X size={16} /></button></div>}
  </div>;
}

function DocumentDetail({ document: doc, history, user, reviewers, loading, busy, onEdit, onMutate, client }) {
  const [reviewerId, setReviewerId] = useState('');
  const [comment, setComment] = useState('');
  const [decision, setDecision] = useState('');
  const [actionError, setActionError] = useState(null);
  async function action(operation, message) {
    setActionError(null);
    try { await onMutate(operation, message); } catch (failure) { setActionError(failure); }
  }
  if (loading) return <aside className="detail-panel"><div className="empty"><LoaderCircle className="spin" size={24} /><p>Opening document…</p></div></aside>;
  if (!doc) return <aside className="detail-panel detail-placeholder"><span className="large-file"><FileText size={32} /></span><h2>A closer look</h2><p>Choose a document to see its content, next step, and review history.</p><div className="mini-flow"><Pencil size={17} /><span /><Clock3 size={17} /><span /><CircleCheck size={17} /></div></aside>;
  const terminal = ['APPROVED', 'REJECTED'].includes(doc.status);
  const steps = [{ label: 'Draft', done: true }, { label: 'In review', done: doc.status !== 'DRAFT' }, { label: terminal ? labels[doc.status] : 'Decision', done: terminal }];
  return <aside className="detail-panel"><div className="detail-kicker"><span>DOCUMENT DETAILS</span><Badge status={doc.status} /></div><h2 className="detail-title">{doc.title}</h2><p className="document-meta">DOC-{doc.id} <span>·</span> Version {doc.version}</p>
    <ol className="progress-steps" aria-label="Approval progress">{steps.map((step, index) => <li key={index} className={step.done ? 'complete' : ''}><span className={doc.status === 'REJECTED' && index === 2 ? 'rejected-step' : ''}>{step.done ? <Check size={13} /> : <span className="step-dot" />}</span><small>{step.label}</small></li>)}</ol>
    <div className="detail-section"><div className="section-label">DOCUMENT CONTENT</div><div className="document-content">{doc.content}</div><p className="updated-label">Last updated {timestamp(doc.updatedAt)}</p></div>
    <div className="detail-section next-step"><div className="section-label">{terminal ? 'REVIEW OUTCOME' : 'NEXT STEP'}</div>
      {doc.status === 'DRAFT' && user.id === doc.ownerId && <><h3>Ready for a fresh pair of eyes?</h3><p>Save your changes, then choose who should review this document.</p><button className="button full" onClick={onEdit} disabled={busy}><Pencil size={15} />Edit draft</button>
        <form onSubmit={e => { e.preventDefault(); action(() => client.submit(doc.id, { reviewerId: Number(reviewerId), version: doc.version }), 'Document sent for review.'); }}>
          <label htmlFor="reviewer">Assign a reviewer</label><select id="reviewer" value={reviewerId} onChange={e => setReviewerId(e.target.value)} required disabled={busy}><option value="">Choose a reviewer</option>{reviewers.map(person => <option key={person.id} value={person.id}>{person.displayName} · {person.email}</option>)}</select>
          {!reviewers.length && <p className="field-note">No reviewers are available. Ask your team to add a reviewer account.</p>}<button className="button primary full" disabled={busy || !reviewerId}><Send size={15} />{busy ? 'Sending…' : 'Send for review'}</button><p className="field-note">Submitting locks the content while it’s reviewed.</p></form></>}
      {doc.status === 'IN_REVIEW' && user.id !== doc.reviewerId && <div className="waiting"><Clock3 size={23} /><h3>In good hands</h3><p>Your document is with reviewer #{doc.reviewerId}. You’ll see their decision here.</p><small>Refresh to check for updates.</small></div>}
      {doc.status === 'IN_REVIEW' && user.id === doc.reviewerId && <><h3>Your perspective matters.</h3><p>Read the document, then record your decision.</p>{!decision ? <div className="decision-buttons"><button className="button primary" onClick={() => setDecision('APPROVED')} disabled={busy}><Check size={16} />Approve</button><button className="button" onClick={() => setDecision('REJECTED')} disabled={busy}><X size={16} />Reject</button></div> : <form onSubmit={e => { e.preventDefault(); action(() => client.decide(doc.id, { decision, comment: comment.trim() || null, version: doc.version }), decision === 'APPROVED' ? 'Document approved.' : 'Rejection recorded.'); }}><label htmlFor="comment">{decision === 'REJECTED' ? 'Reason for rejection' : 'A note for the author (optional)'}</label><textarea id="comment" rows={3} value={comment} maxLength={2000} onChange={e => setComment(e.target.value)} required={decision === 'REJECTED'} disabled={busy} placeholder={decision === 'REJECTED' ? 'Explain what led to your decision…' : 'Share any final thoughts…'} /><p className="field-note">This decision closes the review and cannot be changed.</p><div className="decision-buttons"><button className={`button ${decision === 'REJECTED' ? 'danger' : 'primary'}`} disabled={busy || (decision === 'REJECTED' && !comment.trim())}>{busy ? 'Recording…' : decision === 'REJECTED' ? 'Confirm rejection' : 'Confirm approval'}</button><button type="button" className="button" onClick={() => { setDecision(''); setComment(''); }} disabled={busy}>Cancel</button></div></form>}</>}
      {terminal && <div className={`outcome ${doc.status.toLowerCase()}`}>{doc.status === 'APPROVED' ? <CircleCheck size={23} /> : <CircleX size={23} />}<div><h3>{doc.status === 'APPROVED' ? 'Approved and ready to go.' : 'Review closed with a rejection.'}</h3><p>{doc.status === 'APPROVED' ? 'The final decision is recorded below.' : 'See the reviewer’s reason in the history below.'}</p></div></div>}
      <ErrorMessage error={actionError} />
    </div><div className="detail-section"><div className="section-label">ACTIVITY & HISTORY</div><ol className="timeline"><li><span className="timeline-icon"><FileText size={14} /></span><div><strong>Draft created</strong><p>Author #{doc.ownerId}</p><time dateTime={doc.createdAt}>{timestamp(doc.createdAt)}</time></div></li>{history.map(event => <li key={event.id}><span className={`timeline-icon ${event.toStatus.toLowerCase()}`}>{event.action === 'SUBMITTED' ? <Send size={14} /> : event.action === 'APPROVED' ? <Check size={14} /> : <X size={14} />}</span><div><strong>{event.action === 'SUBMITTED' ? 'Sent for review' : labels[event.toStatus]}</strong><p>{event.actorId === user.id ? 'You' : `User #${event.actorId}`}</p>{event.comment && <blockquote>{event.comment}</blockquote>}<time dateTime={event.createdAt}>{timestamp(event.createdAt)}</time></div></li>)}</ol></div>
  </aside>;
}

function Modal({ children, title, onClose, wide = false }) {
  const ref = useRef(null);
  useEffect(() => { const dialog = ref.current; dialog.showModal(); return () => { dialog.close(); }; }, []);
  return <dialog ref={ref} className={`modal ${wide ? 'wide-modal' : ''}`} aria-labelledby="modal-title" onCancel={e => { e.preventDefault(); onClose(); }}><div className="modal-header"><h2 id="modal-title">{title}</h2><button className="icon-button" onClick={onClose} aria-label="Close dialog"><X size={20} /></button></div>{children}</dialog>;
}

function Editor({ document: doc, onSave, onClose }) {
  const [title, setTitle] = useState(doc.title || '');
  const [content, setContent] = useState(doc.content || '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  function close() {
    if (busy) return;
    const changed = title !== (doc.title || '') || content !== (doc.content || '');
    if (!changed || window.confirm('Discard your unsaved changes?')) onClose();
  }
  return <Modal title={doc.id ? 'Edit your draft' : 'Start something worth sharing'} onClose={close} wide>
    <form className="editor-form" onSubmit={async e => { e.preventDefault(); setBusy(true); setError(null); try { await onSave({ title: title.trim(), content }); } catch (failure) { setError(failure); } finally { setBusy(false); } }}>
      <p className="modal-intro">A clear title and a little context make for a better review.</p><ErrorMessage error={error} />
      <label htmlFor="document-title">Document title</label><input id="document-title" value={title} onChange={e => setTitle(e.target.value)} maxLength={200} placeholder="Give your document a clear name" required autoFocus disabled={busy} />
      <label htmlFor="document-content">Content</label><textarea id="document-content" value={content} onChange={e => setContent(e.target.value)} maxLength={50000} rows={12} placeholder="What would you like to put forward?" required disabled={busy} /><div className="editor-footnote"><span>Saved as a draft. Only you can edit it.</span><span>{content.length.toLocaleString()} / 50,000</span></div>
      <div className="modal-footer"><button type="button" className="button" onClick={close} disabled={busy}>Cancel</button><button className="button primary" disabled={busy || !title.trim() || !content.trim()}>{busy ? <><LoaderCircle size={16} className="spin" />Saving…</> : doc.id ? 'Save changes' : 'Create draft'}</button></div>
    </form></Modal>;
}

function Guide({ onClose }) {
  return <Modal title="A clear path to a decision" onClose={onClose}><div className="guide"><p>One author. One reviewer. Every step in view.</p>{[[Pencil, 'Draft', 'An author creates and edits a document. It stays private until they choose a reviewer.'], [Send, 'In review', 'Submission freezes the content. The assigned reviewer can read the document and make a decision.'], [CircleCheck, 'Approved or rejected', 'The reviewer records a final decision. Rejection includes a reason, and the history keeps the full story.']].map(([Icon, title, text]) => <section key={title}><span><Icon size={23} /></span><div><h3>{title}</h3><p>{text}</p></div></section>)}<div className="guide-note"><ShieldCheck size={20} /><p>Only the owner and assigned reviewer can see a document. Completed reviews cannot be reopened.</p></div><button className="button primary full" onClick={onClose}>Got it</button></div></Modal>;
}
