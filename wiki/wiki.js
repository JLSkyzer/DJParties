'use strict';
(() => {
  const one = (selector, root = document) => root.querySelector(selector);
  const all = (selector, root = document) => [...root.querySelectorAll(selector)];
  const norm = text => String(text || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
  const supported = typeof HTMLDialogElement !== 'undefined' && HTMLDialogElement.prototype.showModal;
  if (!supported) return; // screenshots remain normal links, native chapter details still work.
  const search = one('#search-dialog'), input = one('#search-input'), results = one('#search-results'), status = one('#search-status');
  let lastSearchFocus;
  const records = (window.DJPARTIES_SEARCH || []).map(x => ({...x, nt:norm(x.title), ns:norm(x.section), nx:norm(x.text)}));
  function snippet(record, tokens) {
    const source = record.text || record.section || record.title;
    if (!source) return '';
    const positions = tokens.map(t => record.nx.indexOf(t)).filter(p => p >= 0);
    const start = positions.length ? Math.max(0, Math.min(...positions) - 48) : 0;
    let end = Math.min(source.length, start + 145);
    if (end < source.length) { const i = source.indexOf(' ', end); if (i >= 0 && i < end + 20) end = i; }
    return (start ? '…' : '') + source.slice(start,end).trim() + (end < source.length ? '…' : '');
  }
  function showRecords() {
    const tokens = norm(input.value).trim().split(/\s+/).filter(Boolean).slice(0,12);
    const matches = !tokens.length ? records.filter(x=>!x.section).slice(0,8).map(x=>({x,score:0})) : records.map(x => {
      let score = 0;
      for (const token of tokens) {
        const a=x.nt.includes(token), b=x.ns.includes(token), c=x.nx.includes(token);
        if (!(a || b || c)) return {x,score:0};
        score += (a?7:0) + (b?11:0) + (c?2:0);
      }
      if (x.ns.includes(tokens.join(' '))) score += 12;
      if (x.nt.includes(tokens.join(' '))) score += 8;
      return {x,score};
    }).filter(e=>e.score>0).sort((a,b)=>b.score-a.score);
    results.replaceChildren();
    status.textContent = tokens.length ? (matches.length ? `${matches.length} résultat${matches.length>1?'s':''} · jusqu’à 12 affichés` : 'Aucun résultat. Essaie un terme plus court (ex. boucle, casque, relais).') : 'Choisis un chapitre ou saisis un sujet. Recherche disponible hors ligne.';
    for (const {x} of matches.slice(0,12)) {
      const a=document.createElement('a'); a.href=x.href; a.className='search-result';
      const group=document.createElement('small'); group.textContent=x.title;
      const title=document.createElement('b'); title.textContent=x.section || x.title;
      const p=document.createElement('p'); p.textContent=snippet(x,tokens);
      a.append(group,title,p); results.append(a);
      // A file:// anchor in the active page must also close the modal.
      a.addEventListener('click',()=>search.close());
    }
  }
  function openSearch() {
    if (search.open) { input.focus(); return; }
    lastSearchFocus=document.activeElement;
    search.showModal(); showRecords(); input.focus(); input.select();
  }
  if (records.length) {
    for(const button of all('[data-search-open]')){button.hidden=false;button.addEventListener('click',openSearch);}
    input.addEventListener('input',showRecords);
    input.addEventListener('keydown',e=>{
      if(e.key==='ArrowDown'){const a=one('.search-result',results);if(a){e.preventDefault();a.focus();}}
      if(e.key==='Enter'){const a=one('.search-result',results);if(a){e.preventDefault();a.click();}}
    });
    results.addEventListener('keydown',e=>{
      if(!['ArrowDown','ArrowUp'].includes(e.key))return;
      const links=all('.search-result',results);const i=links.indexOf(document.activeElement);if(i<0)return;
      e.preventDefault();const next=i+(e.key==='ArrowDown'?1:-1);if(next<0)input.focus();else links[Math.min(next,links.length-1)].focus();
    });
    search.addEventListener('close',()=>lastSearchFocus?.focus());
    document.addEventListener('keydown',e=>{
      if((e.ctrlKey || e.metaKey) && e.key.toLowerCase()==='k'){
        e.preventDefault();const current=one('dialog[open]');if(current&&current!==search)current.close();openSearch();
      }
    });
  }
  const zoom=one('#zoom-dialog'), zoomContent=one('#zoom-content'), size=one('#zoom-size'), original=one('#zoom-original'), zoomTitle=one('#zoom-title'), zoomScroll=one('.zoom-scroll',zoom);
  let lastZoomFocus;
  document.addEventListener('click',e=>{
    const link=e.target.closest('a[data-zoom]');
    if(!link||e.defaultPrevented||e.button!==0||e.ctrlKey||e.metaKey||e.shiftKey||e.altKey)return;
    const img=one('img',link);if(!img)return;
    e.preventDefault();lastZoomFocus=link;
    zoomTitle.textContent=img.alt||'Capture en jeu';original.href=link.href;
    const clone=document.createElement('div');clone.className=link.classList.contains('gui')?'hero gui':'hero';
    for(const child of link.children){if(!child.classList.contains('zoom-tag')){const node=child.cloneNode(true);if(node.tagName==='IMG')node.loading='eager';clone.append(node);}}
    zoomContent.replaceChildren(clone); zoomContent.style.setProperty('--natural-width',`${img.naturalWidth||img.width||1600}px`);zoom.style.setProperty('--natural-width',`${img.naturalWidth||img.width||1600}px`);
    zoom.classList.remove('large');size.textContent='Taille réelle';size.setAttribute('aria-pressed','false');
    zoom.showModal();zoomScroll.scrollLeft=0;zoomScroll.scrollTop=0;size.focus();
  });
  size.addEventListener('click',()=>{
    const wide=zoom.classList.toggle('large');size.textContent=wide?'Ajuster':'Taille réelle';size.setAttribute('aria-pressed',String(wide));
    if(!wide){zoomScroll.scrollLeft=0;zoomScroll.scrollTop=0;}
  });
  zoom.addEventListener('close',()=>{zoomContent.replaceChildren();lastZoomFocus?.focus();});
  for(const d of [search,zoom]){
    one('[data-close]',d).addEventListener('click',()=>d.close());
    d.addEventListener('click',e=>{if(e.target===d){const b=d.getBoundingClientRect();if(e.clientX<b.left||e.clientX>b.right||e.clientY<b.top||e.clientY>b.bottom)d.close();}});
  }
  // Search inputs may consume Escape themselves. Explicitly close the active modal first.
  document.addEventListener('keydown',e=>{
    if(e.key==='Escape'){
      const active=one('dialog[open]');
      if(active){e.preventDefault();e.stopPropagation();active.close();}
    }
  },true);
  // Native chapter links work with or without JavaScript; close the mobile panel on navigation.
  const mobile=one('.mobile-nav');
  all('a',mobile).forEach(a=>a.addEventListener('click',()=>{mobile.open=false;}));
  const aside=one('.toc');
  const headings=all('main h2[id]');
  if(aside && headings.length && 'IntersectionObserver' in window){
    const observer=new IntersectionObserver(entries=>{
      for(const entry of entries){if(entry.isIntersecting){all('a',aside).forEach(a=>a.classList.toggle('active',a.hash===`#${entry.target.id}`));}}
    },{rootMargin:'-15% 0px -70% 0px'});headings.forEach(h=>observer.observe(h));
  }
})();
