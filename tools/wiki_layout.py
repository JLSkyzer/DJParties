"""Offline documentation shell and section search for DJParties."""
import html
import json
import re
import unicodedata
from html.parser import HTMLParser

REPO = 'https://github.com/JLSkyzer/DJParties'
RELEASES = REPO + '/releases'
GROUPS = [
    ('Découvrir', [('index','Vue d’ensemble','home'),('installation','Installer le mod','download'),('debuter','Premier mix','disc')]),
    ('Mixer', [('ajouter-un-son','Bibliothèque et USB','library'),('platine','Table de mixage','sliders')]),
    ('Créer une scène', [('sonorisation','Sonorisation','speaker'),('regie','Régie','sliders'),('show','Programmer un show','spark'),('machines','Machines à effets','spark'),('lumieres','Lumières','light')]),
    ('Administrer', [('serveur','Serveur et relais','server')]),
]
ICONS = {
 'home':'<path d="M3 10 12 3l9 7v10H3z"/><path d="M9 20v-6h6v6"/>',
 'disc':'<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2"/><path d="M7 7a7 7 0 0 0-2 5m12 5a7 7 0 0 0 2-5"/>',
 'download':'<path d="M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5"/>',
 'library':'<rect x="4" y="4" width="4" height="16" rx="1"/><rect x="10" y="4" width="4" height="16" rx="1"/><path d="m16 5 3-1 4 15-3 1z"/>',
 'sliders':'<path d="M5 3v18m7-18v18m7-18v18"/><rect x="2" y="7" width="6" height="4" rx="1"/><rect x="9" y="13" width="6" height="4" rx="1"/><rect x="16" y="5" width="6" height="4" rx="1"/>',
 'speaker':'<rect x="5" y="2" width="14" height="20" rx="2"/><circle cx="12" cy="7" r="2"/><circle cx="12" cy="16" r="4"/>',
 'spark':'<path d="m12 2 2.5 7.5L22 12l-7.5 2.5L12 22l-2.5-7.5L2 12l7.5-2.5z"/>',
 'light':'<path d="M9 18h6m-5 3h4M8 14a6 6 0 1 1 8 0l-1 3H9z"/>',
 'server':'<rect x="3" y="3" width="18" height="8" rx="2"/><rect x="3" y="13" width="18" height="8" rx="2"/><path d="M7 7h1m-1 10h1m4-10h5m-5 10h5"/>',
 'search':'<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',
 'menu':'<path d="M3 6h18M3 12h18M3 18h18"/>',
 'arrow':'<path d="M4 12h15m-6-6 6 6-6 6"/>',
 'external':'<path d="M14 4h6v6m0-6-9 9M10 4H4v16h16v-6"/>',
 'expand':'<path d="M9 3H3v6m12-6h6v6M3 15v6h6m12-6v6h-6"/>',
}

def icon(name, cls=''):
    return f'<svg class="icon {cls}" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">{ICONS[name]}</svg>'

class Text(HTMLParser):
    def __init__(self): super().__init__(convert_charrefs=True); self.parts=[]
    def handle_data(self,data): self.parts.append(data)
    def value(self): return ' '.join(' '.join(self.parts).split())

def plain(value):
    p=Text();p.feed(value);return p.value()

def slugify(value):
    clean=unicodedata.normalize('NFKD',value).encode('ascii','ignore').decode().lower()
    return re.sub(r'[^a-z0-9]+','-',clean).strip('-') or 'section'

def annotate_headings(body):
    """Generated headings become stable local anchors for TOC and search."""
    used=set(re.findall(r'\bid="([^"]+)"',body)); sections=[]
    def insert(match):
        inner=match.group(1); title=plain(re.sub(r'<span class="num">.*?</span>','',inner))
        base='section-'+slugify(title); anchor=base; n=2
        while anchor in used: anchor=f'{base}-{n}'; n+=1
        used.add(anchor);sections.append((anchor,title))
        return f'<h2 id="{anchor}">{inner}</h2>'
    return re.sub(r'<h2>(.*?)</h2>',insert,body,flags=re.S),sections

def nav_links(slug, mobile=False):
    chunks=[]
    for group,entries in GROUPS:
        links=''.join(f'<a href="{s}.html"'+(' aria-current="page" class="on"' if slug==s else '')+f'>{icon(i)}<span>{html.escape(label)}</span></a>' for s,label,i in entries)
        chunks.append(f'<div class="nav-group"><p>{group}</p>{links}</div>')
    return ''.join(chunks)

def toc_markup(sections, mobile=False):
    if not sections:return ''
    links=''.join(f'<a href="#{anchor}">{html.escape(title)}</a>' for anchor,title in sections)
    if mobile:
        return f'<details class="toc-inline"><summary>Dans ce chapitre <span>{len(sections)} sections</span></summary><nav aria-label="Sommaire">{links}</nav></details>'
    return f'<aside class="toc" aria-label="Sommaire du chapitre"><p>Dans ce chapitre</p><nav>{links}</nav></aside>'

def render_page(slug,title,body,art,version,capture_version):
    body,sections=annotate_headings(body)
    # The inline TOC is after the opening header on chapter pages (above long content).
    if slug!='index' and sections:
        header_end=body.find('</div>')
        # head() contains inner breadcrumb div; insert after complete header, before chips.
        prefix='<div class="chips">'; pos=body.find(prefix)
        if pos<0: pos=body.find('<section')
        if pos<0: pos=0
        body=body[:pos]+toc_markup(sections,True)+body[pos:]
    current=next((group for group,entries in GROUPS if any(s==slug for s,_,_ in entries)),'Documentation')
    version_label=f'v{html.escape(version)}'
    nav=nav_links(slug)
    class_main='w art' if art else 'w home'
    shell=f'''<!doctype html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="color-scheme" content="dark"><meta name="theme-color" content="#101117"><title>{html.escape(title)} · DJParties</title><link rel="stylesheet" href="style.css"><script defer src="search-index.js"></script><script defer src="wiki.js"></script></head><body>
<a class="skip-link" href="#contenu">Aller au contenu</a>
<header class="topbar"><div class="top-inner"><a href="index.html" class="brand" aria-label="DJParties, accueil"><span class="brand-mark">{icon('disc')}</span><span class="brand-name">DJPARTIES<span class="brand-pro">PRO</span><small>DOCUMENTATION</small></span></a><span class="version-pill">{version_label}</span><div class="top-actions"><button type="button" class="search-trigger" data-search-open hidden aria-label="Rechercher dans le wiki">{icon('search')}<span>Rechercher</span><kbd>Ctrl K</kbd></button><a class="top-repo" href="{REPO}" aria-label="Dépôt GitHub public">{icon('external')}<span>GitHub</span></a></div></div></header>
<details class="mobile-nav"><summary>{icon('menu')}<span>Chapitres</span><span class="mobile-current">{html.escape(current)}</span></summary><nav aria-label="Chapitres sur mobile">{nav}</nav></details>
<div class="layout"><aside class="sidebar"><nav aria-label="Chapitres">{nav}</nav><div class="side-meta"><b>Forge · Minecraft 1.20.1</b><span>Protocole réseau 5</span><a href="installation.html">Installation et compatibilité {icon('arrow')}</a></div></aside><div class="main-column"><main id="contenu" class="{class_main}">{body}</main><footer class="pied"><div><b>DJParties Pro {html.escape(version)}</b><span>Documentation indépendante de Minecraft · Forge 1.20.1.</span><span>Captures authentiques en jeu : {html.escape(capture_version)} ; illustrations historiques indiquées séparément. Simply Light : licence MIT.</span></div><a href="{REPO}">Code source {icon('external')}</a></footer></div>{toc_markup(sections) if art else ''}</div>
<dialog id="search-dialog" class="search-dialog" aria-labelledby="search-title"><div class="dialog-head"><h2 id="search-title">Rechercher dans le wiki</h2><button class="icon-button" type="button" data-close aria-label="Fermer la recherche">×</button></div><label class="search-input">{icon('search')}<input id="search-input" type="search" placeholder="Ex. crossfader, relais, Hot Cue…" autocomplete="off" aria-label="Rechercher un sujet"></label><p class="search-meta" id="search-status" aria-live="polite">Toutes les pages sont indexées hors ligne.</p><div id="search-results" class="search-results"></div></dialog>
<dialog id="zoom-dialog" class="zoom-dialog" aria-labelledby="zoom-title"><div class="dialog-head"><h2 id="zoom-title">Capture en jeu</h2><div class="zoom-actions"><button id="zoom-size" type="button" aria-pressed="false">Taille réelle</button><a id="zoom-original" href="#" target="_blank" rel="noopener">Original {icon('external')}</a><button type="button" class="icon-button" data-close aria-label="Fermer l’image">×</button></div></div><div class="zoom-scroll" tabindex="0" aria-label="Image défilable"><div id="zoom-content"></div></div></dialog>
</body></html>'''
    return shell,body,sections

def index_sections(slug,title,body,sections):
    anchors=list(re.finditer(r'<h2 id="([^"]+)">.*?</h2>',body,re.S)); items=[]
    intro=plain(body[:anchors[0].start()] if anchors else body)
    items.append(dict(title=title,section='',href=f'{slug}.html',text=intro[:2400]))
    for i,((anchor,heading),m) in enumerate(zip(sections,anchors)):
        end=anchors[i+1].start() if i+1<len(anchors) else len(body)
        text=plain(body[m.end():end])
        items.append(dict(title=title,section=heading,href=f'{slug}.html#{anchor}',text=text[:4200]))
    return items

def save_search(path,records):
    data=json.dumps(records,ensure_ascii=False,separators=(',',':')).replace('</','<\\/')
    path.write_text('/* Generated locally from documentation headings and text. */\nwindow.DJPARTIES_SEARCH='+data+';\n',encoding='utf-8',newline='\n')
