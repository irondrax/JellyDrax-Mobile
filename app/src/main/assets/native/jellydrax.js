/* JellyDrax Mobile: design layer, Media Bar and genre rows for the Jellyfin web client.
   The web player (#/video) is never touched. */
(() => {
    if (window.JD) return;
    const bridge = window.JellyDrax;
    const html = document.documentElement;
    let cfg = JSON.parse(bridge.getConfig());
    const deviceId = JSON.parse(bridge.getDeviceInformation()).deviceId;

    // ------------------------------------------------------------------ styles
    const varsEl = document.createElement('style');
    varsEl.id = 'jd-vars';
    const cssEl = document.createElement('link');
    cssEl.id = 'jd-css';
    cssEl.rel = 'stylesheet';
    cssEl.href = '/native/jellydrax.css';

    function setOptionClasses(list) {
        Array.from(html.classList).filter((c) => c.startsWith('jd-o-')).forEach((c) => html.classList.remove(c));
        list.filter(Boolean).forEach((c) => html.classList.add('jd-o-' + c));
    }

    function applyLook() {
        const d = cfg.design || {};
        varsEl.textContent = cfg.css;
        html.classList.toggle('jd-light', !!cfg.light);
        html.classList.toggle('jd-no-backdrops', !cfg.backdrops);
        html.classList.toggle('jd-hide-server-bar', !!(cfg.mediaBar.enabled && cfg.mediaBar.hideServerBar));
        setOptionClasses([
            (cfg.home || {}).hide_mymedia_title !== false && 'hide-mymedia',
            'card-' + (d.card_size || 'm'),
            'cards-' + (d.card_style || 'shadow'),
            'header-' + (d.header_style || 'glass'),
            'sec-' + (d.section_style || 'bar'),
            d.card_titles === false && 'no-card-titles',
            d.wordmark === false && 'no-wordmark',
            d.reduce_motion && 'reduce-motion'
        ]);
        const meta = document.querySelector('meta[name="theme-color"]');
        if (meta) meta.setAttribute('content', getComputedStyle(html).getPropertyValue('--jd-bg').trim() || '#000');
    }

    function attachStyles() {
        const head = document.head || document.documentElement;
        if (!cssEl.isConnected) head.appendChild(cssEl);
        if (!varsEl.isConnected) head.appendChild(varsEl);
    }

    // ------------------------------------------------------------------ routing
    const isPlayerRoute = () => /^#!?\/video/i.test(location.hash);
    const isHomeRoute = () => /^#!?\/(home|home\.html)?(\?|$)/i.test(location.hash) || location.hash === '' || location.hash === '#/';

    let wasPlayer = false;
    function onRoute() {
        const fromPlayer = wasPlayer && !isPlayerRoute();
        wasPlayer = isPlayerRoute();
        // The server needs a moment to register where playback stopped; reload the row a bit later too.
        if (fromPlayer && isHomeRoute()) [2000, 6000].forEach((ms) => setTimeout(refreshContinue, ms));
        html.classList.toggle('jd-player', isPlayerRoute());
        html.classList.toggle('jd-home', isHomeRoute());
        if (!isHomeRoute()) { clearInterval(timer); timer = null; }
        else {
            contStale = true; // "Weiterschauen" is reloaded every time home is shown
            // Fresh Media Bar titles when coming back after a while (never while it is on screen).
            if (bar && items && Date.now() - itemsAt > ITEMS_TTL && !loading) { bar.remove(); bar = null; index = 0; }
        }
        scheduleMount();
    }

    // ------------------------------------------------------------------ api helpers
    const api = () => window.ApiClient;
    const userId = () => { try { return api().getCurrentUserId(); } catch (e) { return null; } };
    const serverId = () => { try { return api().serverId(); } catch (e) { return ''; } };
    const url = (path, q) => api().getUrl(path, q);
    const getJSON = (path, q) => api().getJSON(url(path, q));
    const send = (type, path, q) => api().ajax({ type, url: url(path, q) });
    const typesParam = (t) => t === 'movies' ? 'Movie' : t === 'series' ? 'Series' : 'Movie,Series';

    function runtime(ticks) {
        if (!ticks) return null;
        const min = Math.round(ticks / 600000000);
        if (min < 1) return null;
        const h = Math.floor(min / 60), m = min % 60;
        return h ? (h + ' Std.' + (m ? ' ' + m + ' Min.' : '')) : m + ' Min.';
    }

    function esc(s) {
        return String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }

    function img(item, type, maxWidth) {
        if (type === 'Backdrop') {
            if (item.BackdropImageTags && item.BackdropImageTags.length) {
                return url('Items/' + item.Id + '/Images/Backdrop/0', { maxWidth, quality: 85, tag: item.BackdropImageTags[0] });
            }
            if (item.ParentBackdropImageTags && item.ParentBackdropImageTags.length) {
                return url('Items/' + item.ParentBackdropItemId + '/Images/Backdrop/0', { maxWidth, quality: 85, tag: item.ParentBackdropImageTags[0] });
            }
            return null;
        }
        const tag = item.ImageTags && item.ImageTags[type];
        return tag ? url('Items/' + item.Id + '/Images/' + type, { maxWidth, quality: 88, tag }) : null;
    }

    function navigate(route) {
        if (window.Dashboard && typeof window.Dashboard.navigate === 'function') window.Dashboard.navigate(route);
        else location.hash = '#/' + route;
    }

    function openDetails(item) {
        navigate('details?id=' + item.Id + '&serverId=' + (item.ServerId || serverId()));
    }

    // ================================================================== MEDIA BAR
    let items = null;
    let itemsKey = null;
    let itemsAt = 0;
    const ITEMS_TTL = 30 * 60 * 1000;
    let loading = null;
    const mbOpt = () => cfg.mediaBar;

    async function loadItems() {
        const mb = mbOpt();
        const key = [userId(), mb.source, mb.count, mb.mb_types].join('|');
        if (items && itemsKey === key && Date.now() - itemsAt < ITEMS_TTL) return items;
        if (loading) return loading;
        loading = (async () => {
            const q = {
                userId: userId(),
                IncludeItemTypes: typesParam(mb.mb_types),
                Recursive: true,
                Limit: mb.count,
                Fields: 'Overview,Genres,ProductionYear,OfficialRating,CommunityRating,RunTimeTicks,ChildCount,ImageTags,BackdropImageTags,UserData',
                EnableImageTypes: 'Backdrop,Logo,Primary',
                ImageTypeLimit: 1,
                EnableUserData: true,
                ImageTypes: 'Backdrop'
            };
            switch (mb.source) {
                case 'UNWATCHED': q.SortBy = 'Random'; q.IsPlayed = false; break;
                case 'LATEST': q.SortBy = 'DateCreated'; q.SortOrder = 'Descending'; break;
                case 'TOP_RATED': q.SortBy = 'CommunityRating'; q.SortOrder = 'Descending'; break;
                case 'FAVORITES': q.SortBy = 'Random'; q.Filters = 'IsFavorite'; break;
                default: q.SortBy = 'Random';
            }
            let res = await getJSON('Items', q);
            if (!res.Items || !res.Items.length) {
                delete q.ImageTypes; // libraries without backdrops: fall back to posters
                res = await getJSON('Items', q);
            }
            items = res.Items || [];
            itemsKey = key;
            itemsAt = Date.now();
            return items;
        })();
        try { return await loading; } finally { loading = null; }
    }

    let bar = null;
    let index = 0;
    let timer = null;
    let paused = false;

    function slideHtml(item, i) {
        const mb = mbOpt();
        const ud = item.UserData || {};
        const meta = [];
        if (item.ProductionYear) meta.push('<span>' + item.ProductionYear + '</span>');
        if (item.CommunityRating) meta.push('<span><span class="jd-star">★</span> ' + item.CommunityRating.toFixed(1) + '</span>');
        if (item.OfficialRating) meta.push('<span class="jd-badge">' + esc(item.OfficialRating) + '</span>');
        if (item.Type === 'Series' && item.ChildCount) meta.push('<span>' + (item.ChildCount === 1 ? '1 Staffel' : item.ChildCount + ' Staffeln') + '</span>');
        else if (runtime(item.RunTimeTicks)) meta.push('<span>' + runtime(item.RunTimeTicks) + '</span>');
        if (item.Genres && item.Genres.length) meta.push('<span>' + esc(item.Genres.slice(0, 3).join(' · ')) + '</span>');
        const resumable = ud.PlaybackPositionTicks > 0 && item.RunTimeTicks;
        const pct = resumable ? Math.min(100, Math.round(ud.PlaybackPositionTicks * 100 / item.RunTimeTicks)) : 0;
        const backdrop = img(item, 'Backdrop', 1920);
        const bg = backdrop || img(item, 'Primary', 1200);
        const style = mb.mb_style || 'cinema';
        const logo = mb.mb_logo !== false && style !== 'magazine' ? img(item, 'Logo', 800) : null;
        const poster = style === 'poster' ? (img(item, 'Primary', 500) || null) : null;
        return '<div class="jd-slide' + (i === index ? ' active' : '') + '" data-i="' + i + '">' +
            '<div class="jd-slide-bg' + (backdrop ? '' : ' jd-bg-poster') + '"' + (bg ? ' data-bg="' + esc(bg) + '"' : '') + '></div>' +
            '<div class="jd-slide-shade"></div>' +
            '<div class="jd-slide-content">' +
            (poster ? '<img class="jd-poster" alt="" data-src="' + esc(poster) + '">' : '') +
            '<div class="jd-text">' +
            (logo ? '<img class="jd-logo" alt="' + esc(item.Name) + '" data-src="' + esc(logo) + '">' : '<h2 class="jd-title">' + esc(item.Name) + '</h2>') +
            (mb.mb_meta !== false ? '<div class="jd-meta">' + meta.join('') + '</div>' : '') +
            (mb.mb_overview !== false && item.Overview ? '<p class="jd-overview">' + esc(item.Overview) + '</p>' : '') +
            '<div class="jd-actions-wrap">' + (resumable ? '<div class="jd-progress"><i style="width:' + pct + '%"></i></div>' : '') +
            '<div class="jd-actions">' +
            '<button class="jd-btn jd-btn-play" data-act="play" aria-label="' + (resumable ? 'Fortsetzen' : 'Abspielen') + '"><span class="material-icons play_arrow" aria-hidden="true"></span><span class="jd-btn-label">' + (resumable ? 'Fortsetzen' : 'Abspielen') + '</span></button>' +
            '<button class="jd-btn jd-btn-info" data-act="info" aria-label="Mehr Infos"><span class="material-icons info_outline" aria-hidden="true"></span><span class="jd-btn-label">Mehr Infos</span></button>' +
            (mb.mb_fav !== false ? '<button class="jd-btn jd-btn-info jd-btn-round' + (ud.IsFavorite ? ' jd-fav-on' : '') + '" data-act="fav" aria-label="Favorit"><span class="material-icons ' + (ud.IsFavorite ? 'favorite' : 'favorite_border') + '" aria-hidden="true"></span></button>' : '') +
            '</div></div></div></div></div>';
    }

    function indicatorHtml(n) {
        switch (mbOpt().mb_indicator) {
            case 'none': return '';
            case 'counter': return '<div class="jd-counter"><b>' + (index + 1) + '</b> / ' + n + '</div>';
            case 'bar': return '<div class="jd-timebar"><i></i></div>';
            default:
                return '<div class="jd-dots">' + Array.from({ length: n }, (_, k) =>
                    '<button class="jd-dot' + (k === index ? ' active' : '') + '" data-dot="' + k + '" aria-label="' + (k + 1) + '"></button>').join('') + '</div>';
        }
    }

    function loadImages(i) {
        if (!bar || !items) return;
        [i, (i + 1) % items.length, (i - 1 + items.length) % items.length].forEach((k) => {
            const s = bar.querySelector('.jd-slide[data-i="' + k + '"]');
            if (!s) return;
            const bg = s.querySelector('.jd-slide-bg[data-bg]');
            if (bg) { bg.style.backgroundImage = 'url("' + bg.dataset.bg + '")'; bg.removeAttribute('data-bg'); }
            const lg = s.querySelector('img.jd-logo[data-src]');
            if (lg) {
                lg.onerror = () => { lg.outerHTML = '<h2 class="jd-title">' + esc(lg.alt) + '</h2>'; };
                lg.src = lg.dataset.src; lg.removeAttribute('data-src');
            }
            const ps = s.querySelector('img.jd-poster[data-src]');
            if (ps) { ps.onerror = () => ps.remove(); ps.src = ps.dataset.src; ps.removeAttribute('data-src'); }
        });
    }

    function show(i, dir) {
        if (!bar || !items || !items.length) return;
        const prev = index;
        index = (i + items.length) % items.length;
        bar.style.setProperty('--jd-dir', dir || (index >= prev ? 1 : -1));
        loadImages(index);
        bar.querySelectorAll('.jd-slide').forEach((s) => {
            const k = +s.dataset.i;
            const on = k === index;
            if (on && !s.classList.contains('active')) {
                const bg = s.querySelector('.jd-slide-bg');
                bg.style.animation = 'none'; void bg.offsetWidth; bg.style.animation = '';
            }
            if (!on && s.classList.contains('active')) {
                s.classList.add('leaving');
                setTimeout(() => s.classList.remove('leaving'), 900);
            }
            s.classList.toggle('active', on);
            s.classList.toggle('prev', k === (index - 1 + items.length) % items.length && items.length > 2);
            s.classList.toggle('next', k === (index + 1) % items.length && items.length > 1);
        });
        bar.querySelectorAll('.jd-dot').forEach((d, k) => d.classList.toggle('active', k === index));
        const counter = bar.querySelector('.jd-counter b');
        if (counter) counter.textContent = index + 1;
        const tb = bar.querySelector('.jd-timebar i');
        if (tb) {
            if (mbOpt().mb_autoplay === false) { tb.style.animation = 'none'; tb.style.width = ((index + 1) * 100 / items.length) + '%'; }
            else { tb.style.animation = 'none'; void tb.offsetWidth; tb.style.animation = ''; }
        }
        restartTimer();
    }

    function restartTimer() {
        clearInterval(timer);
        timer = null;
        if (bar) bar.classList.toggle('jd-paused', paused);
        if (!bar || paused || !items || items.length < 2 || mbOpt().mb_autoplay === false) return;
        timer = setInterval(() => {
            if (!bar || !bar.isConnected || bar.offsetParent === null || document.hidden || !isHomeRoute()) return;
            show(index + 1, 1);
        }, Math.max(3, mbOpt().interval) * 1000);
    }

    function buildBar() {
        const mb = mbOpt();
        const el = document.createElement('div');
        el.className = [
            'jd-mb',
            // 16:9 shows the whole picture, so no zoom that would crop it again
            mb.kenBurns && mb.mb_size !== '169' ? 'jd-kenburns' : '',
            'jd-mb-size-' + (mb.mb_size || 'l'),
            mb.mb_layout === 'card' ? 'jd-mb-card' : '',
            mb.mb_align === 'center' ? 'jd-mb-center' : '',
            'jd-mbs-' + (mb.mb_style || 'cinema'),
            // the carousel style has its own movement
            mb.mb_style === 'peek' ? '' : 'jd-tr-' + (mb.mb_transition || 'fade')
        ].filter(Boolean).join(' ');
        const sec = Math.max(3, mb.interval);
        el.style.setProperty('--jd-mb-dur', (sec + 1) + 's');
        el.style.setProperty('--jd-mb-interval', sec + 's');
        el.innerHTML = '<div class="jd-mb-skeleton"></div>';
        wireBar(el);
        loadItems().then((list) => {
            if (!list.length) { el.remove(); if (bar === el) bar = null; return; }
            if (index >= list.length) index = 0;
            el.innerHTML = list.map(slideHtml).join('') + indicatorHtml(list.length);
            show(index, 1);
        }).catch((e) => { console.warn('JellyDrax media bar', e); el.remove(); if (bar === el) bar = null; });
        return el;
    }

    function wireBar(el) {
        let x0 = null, y0 = null, moved = false;
        el.addEventListener('touchstart', (e) => { x0 = e.touches[0].clientX; y0 = e.touches[0].clientY; moved = false; paused = true; restartTimer(); }, { passive: true });
        el.addEventListener('touchmove', (e) => { if (x0 !== null && Math.abs(e.touches[0].clientX - x0) > 12) moved = true; }, { passive: true });
        el.addEventListener('touchend', (e) => {
            paused = false;
            if (x0 === null) return restartTimer();
            const dx = e.changedTouches[0].clientX - x0, dy = e.changedTouches[0].clientY - y0;
            x0 = null;
            if (Math.abs(dx) > 50 && Math.abs(dx) > Math.abs(dy)) show(index + (dx < 0 ? 1 : -1), dx < 0 ? 1 : -1);
            else restartTimer();
        });
        el.addEventListener('click', (e) => {
            if (moved) { moved = false; return; }
            const dot = e.target.closest('[data-dot]');
            if (dot) { show(+dot.dataset.dot); return; }
            const near = e.target.closest('.jd-slide.next, .jd-slide.prev');
            if (near && !near.classList.contains('active')) { show(+near.dataset.i, near.classList.contains('next') ? 1 : -1); return; }
            const btn = e.target.closest('[data-act]');
            const item = items && items[index];
            if (!item) return;
            if (!btn) { if (!e.target.closest('.jd-dots, .jd-counter, .jd-timebar')) openDetails(item); return; }
            e.preventDefault();
            e.stopPropagation();
            if (btn.dataset.act === 'play') play(item);
            else if (btn.dataset.act === 'info') openDetails(item);
            else if (btn.dataset.act === 'fav') toggleFavorite(item, btn);
        });
    }

    /** Start playback in the web client's own player by sending this session a remote "PlayNow" command. */
    async function play(item) {
        try {
            const sessions = await getJSON('Sessions', { deviceId: deviceId });
            const s = (sessions || []).find((x) => x.DeviceId === deviceId);
            if (!s) throw new Error('no session');
            const q = { playCommand: 'PlayNow', itemIds: item.Id };
            const ud = item.UserData || {};
            if (item.Type !== 'Series' && ud.PlaybackPositionTicks > 0) q.startPositionTicks = ud.PlaybackPositionTicks;
            await send('POST', 'Sessions/' + s.Id + '/Playing', q);
            setTimeout(() => { if (!isPlayerRoute() && isHomeRoute()) playViaDetails(item); }, 4500);
        } catch (e) {
            console.warn('JellyDrax: remote play failed, using details page', e);
            playViaDetails(item);
        }
    }

    function playViaDetails(item) {
        openDetails(item);
        const started = Date.now();
        const poll = setInterval(() => {
            const btn = document.querySelector('.page:not(.hide) .mainDetailButtons .btnResume:not(.hide)') ||
                document.querySelector('.page:not(.hide) .mainDetailButtons .btnPlay:not(.hide)');
            if (btn) { clearInterval(poll); btn.click(); }
            if (Date.now() - started > 8000) clearInterval(poll);
        }, 250);
    }

    async function toggleFavorite(item, btn) {
        const ud = item.UserData = item.UserData || {};
        const on = !ud.IsFavorite;
        try {
            await send(on ? 'POST' : 'DELETE', 'UserFavoriteItems/' + item.Id, { userId: userId() });
        } catch (e) {
            await send(on ? 'POST' : 'DELETE', 'Users/' + userId() + '/FavoriteItems/' + item.Id);
        }
        ud.IsFavorite = on;
        btn.classList.toggle('jd-fav-on', on);
        btn.querySelector('.material-icons').className = 'material-icons ' + (on ? 'favorite' : 'favorite_border');
    }

    // ================================================================== GENRE ROWS
    let genreBox = null;
    let genreData = null;
    let genreKey = null;
    const gOpt = () => cfg.genres || {};

    async function loadGenreRows() {
        const g = gOpt();
        const list = g.list || [];
        const key = [userId(), list.map((x) => x.id).join(','), g.genre_sort, g.genre_types, g.genre_count, g.genre_shape].join('|');
        if (genreData && genreKey === key) return genreData;
        const sort = { latest: ['DateCreated', 'Descending'], rating: ['CommunityRating', 'Descending'], name: ['SortName', 'Ascending'] }[g.genre_sort] || ['Random', 'Ascending'];
        const rows = await Promise.all(list.map(async (genre) => {
            try {
                const res = await getJSON('Items', {
                    userId: userId(),
                    GenreIds: genre.id,
                    IncludeItemTypes: typesParam(g.genre_types),
                    Recursive: true,
                    Limit: g.genre_count || 16,
                    SortBy: sort[0],
                    SortOrder: sort[1],
                    Fields: 'ProductionYear,ImageTags,BackdropImageTags,UserData,RunTimeTicks',
                    EnableImageTypes: 'Primary,Backdrop,Thumb',
                    ImageTypeLimit: 1,
                    EnableUserData: true
                });
                return { genre, items: res.Items || [] };
            } catch (e) {
                return { genre, items: [] };
            }
        }));
        genreData = rows.filter((r) => r.items.length);
        genreKey = key;
        return genreData;
    }

    function cardHtml(item, wide) {
        const src = wide
            ? (img(item, 'Thumb', 640) || img(item, 'Backdrop', 640) || img(item, 'Primary', 640))
            : (img(item, 'Primary', 360) || img(item, 'Thumb', 360));
        const ud = item.UserData || {};
        const pct = ud.PlaybackPositionTicks > 0 && item.RunTimeTicks ? Math.min(100, Math.round(ud.PlaybackPositionTicks * 100 / item.RunTimeTicks)) : 0;
        return '<button class="jd-card" data-id="' + item.Id + '">' +
            '<span class="jd-card-img">' +
            (src ? '<img class="jd-card-pic" decoding="async" alt="" data-src="' + esc(src) + '">'
                 : '<span class="jd-card-fallback">' + esc(item.Name) + '</span>') +
            (ud.Played ? '<span class="jd-card-check material-icons check" aria-hidden="true"></span>' : '') +
            (pct ? '<span class="jd-card-progress"><i style="width:' + pct + '%"></i></span>' : '') +
            '</span>' +
            '<span class="jd-card-title">' + esc(item.Name) + '</span>' +
            '<span class="jd-card-sub">' + (item.ProductionYear || '') + '</span>' +
            '</button>';
    }

    /*LAZY-START*/
    /**
     * Covers are loaded only when needed: a row is armed once it comes within 400px of the screen,
     * then only the covers inside the visible part of that row (plus ~half a screen ahead) are fetched.
     */
    const lazyRows = (() => {
        const load = (imgEl) => { imgEl.src = imgEl.dataset.src; imgEl.removeAttribute('data-src'); };
        if (!('IntersectionObserver' in window)) {
            return (root) => root.querySelectorAll('img[data-src]').forEach(load);
        }
        const arm = (row) => {
            const scroller = row.querySelector('.jd-row-scroll');
            const io = new IntersectionObserver((entries) => entries.forEach((e) => {
                if (e.isIntersecting) { io.unobserve(e.target); load(e.target); }
            }), { root: scroller, rootMargin: '0px 60% 0px 0px' });
            scroller.querySelectorAll('img[data-src]').forEach((i) => io.observe(i));
        };
        const rowIO = new IntersectionObserver((entries) => entries.forEach((e) => {
            if (e.isIntersecting) { rowIO.unobserve(e.target); arm(e.target); }
        }), { rootMargin: '400px 0px' });
        return (root) => root.querySelectorAll('.jd-row').forEach((row) => rowIO.observe(row));
    })();
    /*LAZY-END*/

    function buildGenres() {
        const g = gOpt();
        const el = document.createElement('div');
        el.className = 'jd-genres' + (g.genre_shape === 'wide' ? ' jd-genres-wide' : '');
        loadGenreRows().then((rows) => {
            el.innerHTML = rows.map((r) =>
                '<section class="jd-row verticalSection">' +
                '<div class="jd-row-head sectionTitleContainer">' +
                '<h2 class="sectionTitle sectionTitle-cards jd-row-title">' + esc(r.genre.name) + '</h2>' +
                '<button class="jd-row-more" data-genre="' + esc(r.genre.id) + '">Alle<span class="material-icons chevron_right" aria-hidden="true"></span></button>' +
                '</div>' +
                '<div class="jd-row-scroll">' + r.items.map((it) => cardHtml(it, g.genre_shape === 'wide')).join('') + '</div>' +
                '</section>').join('');
            el._items = new Map(rows.flatMap((r) => r.items.map((it) => [it.Id, it])));
            lazyRows(el);
        }).catch((e) => console.warn('JellyDrax genres', e));
        el.addEventListener('click', (e) => {
            const more = e.target.closest('[data-genre]');
            if (more) { navigate('list?genreId=' + more.dataset.genre + '&serverId=' + serverId()); return; }
            const card = e.target.closest('.jd-card');
            if (card && el._items) { const it = el._items.get(card.dataset.id); if (it) openDetails(it); }
        });
        return el;
    }

    // ================================================================== CONTINUE WATCHING
    // One row "Weiterschauen" instead of the server's "Weiterschauen" and "Als Nächstes".
    let contBox = null;
    let contStale = true;
    const hOpt = () => cfg.home || {};

    /** The server's video resume and next-up sections inside the home container. */
    function findServerSections(container) {
        let resume = null, nextUp = null;
        Array.from(container.children).forEach((sec) => {
            if (sec === contBox || !sec.querySelector('.itemsContainer[data-monitor="videoplayback,markplayed"]')) return;
            if (sec.querySelector('a[href*="nextup"], .sectionTitleContainer')) nextUp = nextUp || sec;
            else resume = resume || sec;
        });
        return [resume, nextUp].filter(Boolean);
    }

    function releaseServerSections() {
        document.querySelectorAll('.jd-merged').forEach((e) => e.classList.remove('jd-merged'));
    }

    async function loadContinue() {
        const uid = userId();
        const common = {
            userId: uid, Limit: 24, EnableTotalRecordCount: false, EnableUserData: true, ImageTypeLimit: 1,
            Fields: 'PrimaryImageAspectRatio,UserData,RunTimeTicks,ProductionYear',
            EnableImageTypes: 'Primary,Backdrop,Thumb'
        };
        const resumeQ = Object.assign({ MediaTypes: 'Video' }, common);
        const resume = await getJSON('UserItems/Resume', resumeQ)
            .catch(() => getJSON('Users/' + uid + '/Items/Resume', resumeQ))
            .catch(() => ({ Items: [] }));
        const next = await getJSON('Shows/NextUp', Object.assign({ EnableResumable: false, DisableFirstEpisode: false, EnableRewatching: false }, common))
            .catch(() => ({ Items: [] }));
        const started = (resume.Items || []).slice().sort((a, b) =>
            String((b.UserData || {}).LastPlayedDate || '').localeCompare(String((a.UserData || {}).LastPlayedDate || '')));
        const ids = new Set(started.map((i) => i.Id));
        const series = new Set(started.map((i) => i.SeriesId).filter(Boolean));
        const upcoming = (next.Items || []).filter((i) => !ids.has(i.Id) && !series.has(i.SeriesId))
            .map((i) => Object.assign(i, { _nextUp: true }));
        return started.concat(upcoming);
    }

    function continueImage(it) {
        if (it.Type === 'Episode') {
            return img(it, 'Primary', 640) ||
                (it.ParentThumbItemId && it.ParentThumbImageTag ? url('Items/' + it.ParentThumbItemId + '/Images/Thumb', { maxWidth: 640, quality: 88, tag: it.ParentThumbImageTag }) : null) ||
                img(it, 'Backdrop', 640);
        }
        return img(it, 'Thumb', 640) || img(it, 'Backdrop', 640) || img(it, 'Primary', 640);
    }

    function continueCard(it) {
        const ud = it.UserData || {};
        const pct = ud.PlaybackPositionTicks > 0 && it.RunTimeTicks ? Math.min(100, Math.max(2, Math.round(ud.PlaybackPositionTicks * 100 / it.RunTimeTicks))) : 0;
        const src = continueImage(it);
        const ep = it.Type === 'Episode';
        const se = ep ? ((it.ParentIndexNumber != null ? 'S' + it.ParentIndexNumber : '') + (it.IndexNumber != null ? 'E' + it.IndexNumber : '')) : '';
        const title = ep ? (it.SeriesName || it.Name) : it.Name;
        const sub = ep ? [se, it.Name].filter(Boolean).join(' · ') : (it.ProductionYear || '');
        return '<button class="jd-card" data-id="' + it.Id + '">' +
            '<span class="jd-card-img">' +
            (src ? '<img class="jd-card-pic" decoding="async" alt="" data-src="' + esc(src) + '">' : '<span class="jd-card-fallback">' + esc(title) + '</span>') +
            (it._nextUp ? '<span class="jd-card-tag">Nächste Folge</span>' : '') +
            '<span class="jd-card-play material-icons play_arrow" data-play aria-label="Abspielen"></span>' +
            (pct ? '<span class="jd-card-progress"><i style="width:' + pct + '%"></i></span>' : '') +
            '</span>' +
            '<span class="jd-card-title">' + esc(title) + '</span>' +
            '<span class="jd-card-sub">' + esc(sub) + '</span>' +
            '</button>';
    }

    function renderContinue(el, list) {
        el._items = new Map(list.map((i) => [i.Id, i]));
        const key = list.map((i) => i.Id + ':' + ((i.UserData || {}).PlaybackPositionTicks || 0)).join(',');
        if (el._key === key) return; // nothing changed: keep scroll position and images
        el._key = key;
        el.innerHTML = list.length
            ? '<section class="jd-row verticalSection">' +
              '<div class="jd-row-head sectionTitleContainer"><h2 class="sectionTitle sectionTitle-cards jd-row-title">Weiterschauen</h2></div>' +
              '<div class="jd-row-scroll">' + list.map(continueCard).join('') + '</div></section>'
            : '';
        lazyRows(el);
    }

    function buildContinue() {
        const el = document.createElement('div');
        el.className = 'jd-continue jd-genres-wide';
        el.addEventListener('click', (e) => {
            const card = e.target.closest('.jd-card');
            const it = card && el._items && el._items.get(card.dataset.id);
            if (!it) return;
            if (e.target.closest('[data-play]')) play(it); else openDetails(it);
        });
        loadContinue().then((list) => renderContinue(el, list)).catch((e) => console.warn('JellyDrax continue', e));
        return el;
    }

    /** Reloads the row in place (no flicker when nothing changed). */
    function refreshContinue() {
        const el = contBox;
        if (!el || !el.isConnected || !isHomeRoute()) return;
        loadContinue().then((list) => { if (el === contBox) renderContinue(el, list); }).catch(() => {});
    }

    function mountContinue(container) {
        const targets = findServerSections(container);
        if (!targets.length) return;
        targets.forEach((t) => t.classList.add('jd-merged'));
        const first = targets[0];
        if (!contStale && contBox && contBox.isConnected && contBox.nextElementSibling === first) return;
        if (contStale || !contBox) {
            if (contBox) contBox.remove();
            contBox = buildContinue();
            contStale = false;
        }
        container.insertBefore(contBox, first);
    }

    // ================================================================== mounting
    let mountTimer = null;
    function scheduleMount() {
        clearTimeout(mountTimer);
        mountTimer = setTimeout(mount, 120);
    }

    /** DOM changes only matter outside the player; the player OSD changes the DOM many times a second. */
    function onDomChange() {
        if (!html.classList.contains('jd-player')) scheduleMount();
    }

    function ensureWordmark() {
        const visible = (e) => e && e.offsetParent !== null;
        const toolbar = Array.from(document.querySelectorAll('header.MuiAppBar-root .MuiToolbar-root')).find(visible);
        const legacy = Array.from(document.querySelectorAll('.skinHeader .headerLeft')).find(visible);
        const host = toolbar || legacy;
        if (!host) return;
        let w = document.querySelector('.jd-wordmark');
        if (!w) {
            w = document.createElement('span');
            w.className = 'jd-wordmark';
            w.innerHTML = 'JellyDrax<span class="jd-wm-script">Mobile</span>';
        }
        const menuButton = toolbar && toolbar.querySelector(':scope > .MuiIconButton-root:first-child');
        if (menuButton) { if (menuButton.nextElementSibling !== w) menuButton.after(w); }
        else if (!toolbar && w.parentElement !== host) host.appendChild(w);
    }

    function serverBarVisible() {
        const s = document.getElementById('slides-container');
        return !!(s && s.offsetParent !== null && getComputedStyle(s).display !== 'none');
    }

    function mount() {
        attachStyles();
        if (bar && isHomeRoute() && !timer && items && items.length > 1) restartTimer();
        ensureWordmark();
        const home = isHomeRoute() && userId();
        if (!cfg.mediaBar.enabled && bar) { bar.remove(); bar = null; }
        const g = gOpt();
        const wantGenres = g.enabled && g.list && g.list.length;
        if (!wantGenres && genreBox) { genreBox.remove(); genreBox = null; }
        if (!home) return;
        const container = Array.from(document.querySelectorAll('.homeSectionsContainer')).find((c) => c.offsetParent !== null);
        if (!container) return;

        if (hOpt().merge_continue !== false) mountContinue(container);
        else if (contBox) { contBox.remove(); contBox = null; releaseServerSections(); }

        if (cfg.mediaBar.enabled) {
            if (!(bar && bar.isConnected && bar.parentElement === container.parentElement)) {
                if (bar) bar.remove();
                bar = buildBar();
                if (document.querySelector('.layout-desktop')) bar.classList.add('jd-wide');
                const anchor = genreBox && genreBox.isConnected && genreBox.nextElementSibling === container ? genreBox : container;
                container.parentElement.insertBefore(bar, anchor);
            }
        }

        if (wantGenres) {
            // Above the server rows unless a visible server media bar would overlap them.
            const top = g.genre_pos !== 'bottom' && !serverBarVisible();
            const ok = genreBox && genreBox.isConnected && genreBox.parentElement === container.parentElement &&
                (top ? genreBox.nextElementSibling === container : genreBox.previousElementSibling === container);
            if (!ok) {
                if (!genreBox || !genreBox.isConnected) genreBox = buildGenres();
                if (top) container.parentElement.insertBefore(genreBox, container);
                else container.after(genreBox);
            }
        }
    }

    // ------------------------------------------------------------------ ready signal
    // The app keeps its own loading screen up until the web client looks finished, so Jellyfin's
    // splash logo, its spinner and the unstyled home page never show.
    let readySent = false;
    let homeSeenAt = 0;
    function checkReady() {
        if (readySent) return;
        if (!cssEl.sheet) return;
        const shown = (sel) => Array.from(document.querySelectorAll(sel)).find((e) => e.offsetParent !== null && e.getBoundingClientRect().height > 0);
        if (!userId()) {
            // not signed in: wait for the login or server form
            if (!shown('.manualLoginForm, .loginPage form, #loginPage form, .selectServerPage .cardBox, form')) return;
        } else if (isHomeRoute()) {
            // signed in: wait for real home content
            const container = shown('.homeSectionsContainer');
            if (!container || !container.querySelector('.card, .homeLibraryButton, .jd-row')) return;
            homeSeenAt = homeSeenAt || Date.now();
            const barDone = !cfg.mediaBar.enabled || (bar && bar.isConnected && !bar.querySelector('.jd-mb-skeleton'));
            if (!barDone && Date.now() - homeSeenAt < 1500) return;
        } else if (!shown('.page:not(.hide) .card, .page:not(.hide) .detailPagePrimaryContainer, .page:not(.hide) .listItem, .page:not(.hide) form')) {
            return; // another page: wait until it shows content
        }
        readySent = true;
        clearInterval(readyTimer);
        try { if (bridge.onReady) bridge.onReady(); } catch (e) { /* older app */ }
    }
    const readyTimer = setInterval(checkReady, 120);

    // ------------------------------------------------------------------ public API (called from Android)
    window.JD = {
        reload() {
            const old = JSON.stringify([cfg.mediaBar, cfg.genres, cfg.home]);
            cfg = JSON.parse(bridge.getConfig());
            applyLook();
            if (JSON.stringify(cfg.home) !== JSON.stringify(JSON.parse(old)[2])) {
                if (contBox) { contBox.remove(); contBox = null; }
                releaseServerSections();
                contStale = true;
            }
            if (old !== JSON.stringify([cfg.mediaBar, cfg.genres, cfg.home])) {
                items = null; index = 0; genreData = null;
                if (bar) { bar.remove(); bar = null; }
                if (genreBox) { genreBox.remove(); genreBox = null; }
            }
            scheduleMount();
        },
        refreshItems() {
            items = null; genreData = null;
            if (bar) { bar.remove(); bar = null; }
            if (genreBox) { genreBox.remove(); genreBox = null; }
            scheduleMount();
        }
    };

    applyLook();
    attachStyles();
    onRoute();
    window.addEventListener('hashchange', onRoute);
    document.addEventListener('viewshow', onRoute);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) restartTimer(); });
    new MutationObserver(onDomChange).observe(document.documentElement, { childList: true, subtree: true });
})();
