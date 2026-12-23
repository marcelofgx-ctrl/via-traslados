export function createOwnerComponent(host, adapter, labels) {
 const summary = document.createElement('p');
 const status = document.createElement('p');
 const accept = document.createElement('button');
 status.setAttribute('role', 'status');
 status.setAttribute('aria-live', 'polite');
 accept.type = 'button';
 accept.textContent = labels.accept;
 accept.disabled = true;
 host.replaceChildren(summary, status, accept);
 let active = true, generation = 0;
 const validKey = key => typeof key === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(key);
 const session = () => {
  try { const key = adapter.getSessionKey(); return validKey(key) ? key : null; }
  catch (_) { return null; }
 };
 const unsubscribe = adapter.subscribeSessionChanges(() => {
  generation++;
  summary.textContent = '';
  status.textContent = '';
  accept.disabled = true;
 });
 accept.addEventListener('click', async () => {
  const key = session(), version = generation;
  if (!active || !key || accept.disabled) return;
  accept.disabled = true;
  status.textContent = labels.pending;
  try {
   await adapter.accept(key);
   if (active && generation === version && session() === key) status.textContent = labels.checkStatus;
  } catch (_) {
   if (active && generation === version && session() === key) status.textContent = labels.error;
  }
 });
 return {
  async load() {
   const key = session(), version = ++generation;
   accept.disabled = true;
   summary.textContent = '';
   if (!active || !key) { status.textContent = labels.error; return; }
   status.textContent = labels.pending;
   try {
    const data = await adapter.load(key);
    const text = adapter.present(data);
    if (!active || generation !== version || session() !== key) return;
    if (typeof text !== 'string') throw Error('Invalid presentation');
    summary.textContent = text;
    status.textContent = '';
    accept.disabled = adapter.canAccept(data) !== true;
   } catch (_) {
    if (active && generation === version && session() === key) {
     summary.textContent = '';
     status.textContent = labels.error;
    }
   }
  },
  destroy() {
   active = false;
   if (typeof unsubscribe === 'function') unsubscribe();
   host.replaceChildren();
  }
 };
}
