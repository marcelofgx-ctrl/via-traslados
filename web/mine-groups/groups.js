(() => {
 'use strict';
 const copy = {
  es: {label:'Agrupar reservas', flat:'Lista', week:'Semana', month:'Mes', unknown:'Sin fecha programada', shown:'mostradas'},
  en: {label:'Group bookings', flat:'List', week:'Week', month:'Month', unknown:'No scheduled date', shown:'shown'},
  pt: {label:'Agrupar reservas', flat:'Lista', week:'Semana', month:'Mês', unknown:'Sem data programada', shown:'exibidas'}
 };
 const esc = value => String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const calendar = value => {
  if(typeof value !== 'string') return null;
  const date = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if(date) {
   const d = new Date(Date.UTC(+date[1], +date[2]-1, +date[3]));
   return d.toISOString().slice(0,10) === value ? d : null;
  }
  if(!/^\d{4}-\d{2}-\d{2}T.*(?:Z|[+-]\d{2}:\d{2})$/i.test(value) || !calendar(value.slice(0,10))) return null;
  const instant = new Date(value);
  if(!Number.isFinite(instant.getTime())) return null;
  const parts = new Intl.DateTimeFormat('en-CA', {timeZone:'America/Montevideo', year:'numeric', month:'2-digit', day:'2-digit'}).formatToParts(instant);
  const part = name => parts.find(x => x.type === name).value;
  return calendar(`${part('year')}-${part('month')}-${part('day')}`);
 };
 const keyFor = (row, mode) => {
  const date = calendar(row.date);
  if(!date) return '';
  if(mode === 'month') return date.toISOString().slice(0,7);
  date.setUTCDate(date.getUTCDate() - (date.getUTCDay()+6)%7);
  return date.toISOString().slice(0,10);
 };
 window.ViaMineGroups = (tabs, container, redraw) => {
  let mode = 'flat', tab = 'active';
  const closed = new Set();
  const control = document.createElement('div');
  control.className = 'via-mine-grouping';
  control.setAttribute('translate','no');
  tabs.after(control);
  const text = () => copy[ViaLanguage.code] || copy.es;
  function controls() {
   const t = text();
   control.innerHTML = `<span>${t.label}</span><div role="group" aria-label="${t.label}">${['flat','week','month'].map(x =>
    `<button type="button" data-group="${x}" aria-pressed="${mode===x}">${t[x]}</button>`).join('')}</div>`;
  }
  control.addEventListener('click', event => {
   const button = event.target.closest('button[data-group]');
   if(!button || button.dataset.group === mode) return;
   mode = button.dataset.group;
   controls();
   redraw();
  });
  document.addEventListener('via-language', () => { controls(); redraw(); });
  controls();
  return {
   dateText(value, original) {
    const date = calendar(value);
    if(!date) return text().unknown;
    if(/^\d{4}-\d{2}-\d{2}$/.test(value)) return original(value);
    return new Intl.DateTimeFormat(ViaLanguage.locale, {timeZone:'UTC',weekday:'short',day:'numeric',month:'short'}).format(date);
   },
   order(rows, activeTab) {
    tab = activeTab;
    if(mode === 'flat') return rows;
    return [...rows].sort((a,b) => {
     const da = calendar(a.date), db = calendar(b.date);
     if(!da || !db) return da ? -1 : db ? 1 : 0;
     const cmp = da.getTime()-db.getTime() || String(a.time||'').localeCompare(String(b.time||''));
     return tab === 'history' ? -cmp : cmp;
    });
   },
   render(rows, item) {
    if(mode === 'flat') return rows.map(item).join('');
    const groups = new Map();
    for(const row of rows) {
     const key = keyFor(row, mode);
     if(!groups.has(key)) groups.set(key, []);
     groups.get(key).push(row);
    }
    const format = (date, options) => new Intl.DateTimeFormat(ViaLanguage.locale, {...options,timeZone:'UTC'}).format(date);
    return [...groups].map(([key, entries]) => {
     let title = text().unknown;
     if(key) {
      const start = calendar(mode === 'month' ? key+'-01' : key);
      if(mode === 'month') title = format(start, {month:'long',year:'numeric'});
      else {
       const end = new Date(start); end.setUTCDate(end.getUTCDate()+6);
       title = format(start,{day:'numeric',month:'short',year:'numeric'})+' – '+format(end,{day:'numeric',month:'short',year:'numeric'});
      }
     }
     const id = `${tab}:${mode}:${key}`;
     return `<details class="via-mine-group" data-group-id="${esc(id)}"${closed.has(id)?'':' open'}><summary><span>${esc(title)}</span><small>${entries.length} ${text().shown}</small></summary><div>${entries.map(item).join('')}</div></details>`;
    }).join('');
   },
   listen() {
    container.querySelectorAll('details.via-mine-group').forEach(group => group.addEventListener('toggle', () => {
     if(group.open) closed.delete(group.dataset.groupId); else closed.add(group.dataset.groupId);
    }));
   }
  };
 };
})();
