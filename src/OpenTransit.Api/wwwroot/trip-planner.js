// OpenTransit Multi-Leg Cross-Country Trip Planner (Web)
// Uses the real normal search bar for adding legs, drag-and-drop reordering, and link sharing/importing.
(() => {
    const STORAGE_KEY = 'opentransit_planned_trips_v1';

    const tabSearch = document.getElementById('tab-mode-search');
    const tabPlanner = document.getElementById('tab-mode-planner');
    const tabBadge = document.getElementById('planner-tab-badge');
    const searchView = document.getElementById('search-mode-view');
    const pickingBanner = document.getElementById('planner-picking-banner');
    const plannerSection = document.getElementById('planner-section');
    if (!tabSearch || !tabPlanner || !searchView || !plannerSection) return;

    const L = (cs, en) => (typeof currentLang !== 'undefined' && currentLang === 'en') ? en : cs;

    function uid() {
        return Math.random().toString(36).slice(2, 10) + Date.now().toString(36).slice(-4);
    }

    function loadTrips() {
        try {
            const raw = localStorage.getItem(STORAGE_KEY);
            const parsed = raw ? JSON.parse(raw) : [];
            if (Array.isArray(parsed) && parsed.length > 0) return parsed;
        } catch { /* ignore */ }
        return [{ id: uid(), name: L('Moje cesta', 'My Trip'), legs: [] }];
    }

    let trips = loadTrips();
    let activeTripId = trips[0].id;
    let activeMode = 'search'; // 'search' | 'planner'
    let pickingForPlanner = false;
    let dragFromIdx = null;
    let shareToastMsg = '';
    let pendingSharedTrip = null; // { id, name, legs } fetched from /?trip=<id>

    function saveTrips() {
        try {
            localStorage.setItem(STORAGE_KEY, JSON.stringify(trips));
        } catch { /* ignore */ }
        updateTabBadge();
    }

    function getActiveTrip() {
        let tr = trips.find(x => x.id === activeTripId);
        if (!tr) {
            if (trips.length === 0) trips.push({ id: uid(), name: L('Moje cesta', 'My Trip'), legs: [] });
            tr = trips[0];
            activeTripId = tr.id;
        }
        return tr;
    }

    function updateTabBadge() {
        const count = getActiveTrip().legs.length;
        if (!tabBadge) return;
        tabBadge.textContent = String(count);
        tabBadge.classList.toggle('hidden', count === 0);
    }

    function renderPickingBanner() {
        if (!pickingBanner) return;
        if (!pickingForPlanner || activeMode !== 'search') {
            pickingBanner.classList.add('hidden');
            pickingBanner.innerHTML = '';
            return;
        }
        const trip = getActiveTrip();
        pickingBanner.innerHTML = `
            <div class="planner-picking-inner">
                <div class="planner-picking-text">
                    ${ci('route')}
                    <span>${escapeHtml(L('Přidáváš spoj do cesty:', 'Adding connection to trip:'))} <strong>${escapeHtml(trip.name)}</strong> — ${escapeHtml(L('vyhledej spoj a klikni na „+ Do cesty“', 'search and click "+ Plan"'))}</span>
                </div>
                <button type="button" id="planner-back-btn" class="btn-secondary planner-sm-btn">
                    <span>${escapeHtml(L('Zpět do plánovače', 'Back to Planner'))}</span>
                </button>
            </div>
        `;
        pickingBanner.classList.remove('hidden');
        document.getElementById('planner-back-btn')?.addEventListener('click', () => {
            pickingForPlanner = false;
            setMode('planner');
        });
    }

    function setMode(mode) {
        activeMode = mode;
        const isPlanner = mode === 'planner';
        if (isPlanner) pickingForPlanner = false;
        tabSearch.classList.toggle('active', !isPlanner);
        tabPlanner.classList.toggle('active', isPlanner);
        tabSearch.setAttribute('aria-selected', String(!isPlanner));
        tabPlanner.setAttribute('aria-selected', String(isPlanner));
        searchView.classList.toggle('hidden', isPlanner);
        plannerSection.classList.toggle('hidden', !isPlanner);
        renderPickingBanner();
        if (isPlanner) renderPlanner();
    }

    tabSearch.addEventListener('click', () => {
        pickingForPlanner = false;
        setMode('search');
    });
    tabPlanner.addEventListener('click', () => setMode('planner'));

    function parseLegEpochMin(dateStr, timeStr) {
        if (!dateStr || !timeStr) return null;
        const m = /^(\d{2}):(\d{2})(?:\s*\(\+(\d+)d\))?$/.exec(String(timeStr).trim());
        if (!m) return null;
        const base = new Date(`${dateStr}T00:00:00`);
        if (Number.isNaN(base.getTime())) return null;
        const extraDays = m[3] ? Number(m[3]) : 0;
        return Math.floor(base.getTime() / 60000) + extraDays * 1440 + Number(m[1]) * 60 + Number(m[2]);
    }

    function epochMinToLocalIso(epochMin) {
        const dt = new Date(epochMin * 60000);
        const pad = n => String(n).padStart(2, '0');
        return `${dt.getFullYear()}-${pad(dt.getMonth() + 1)}-${pad(dt.getDate())}T${pad(dt.getHours())}:${pad(dt.getMinutes())}`;
    }

    function haversineMeters(lat1, lon1, lat2, lon2) {
        if (!lat1 || !lon1 || !lat2 || !lon2) return null;
        const R = 6371000;
        const toRad = d => d * Math.PI / 180;
        const dLat = toRad(lat2 - lat1);
        const dLon = toRad(lon2 - lon1);
        const a = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
        return 2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    function formatShortDate(dateStr) {
        if (!dateStr) return '';
        const p = dateStr.split('-');
        return p.length === 3 ? `${Number(p[2])}. ${Number(p[1])}.` : dateStr;
    }

    function addJourneyToTrip(journey, baseDateStr, countryCode) {
        const trip = getActiveTrip();
        const cc = (countryCode || 'cz').toLowerCase();
        const transitLegs = (journey.legs || []).filter(l => !l.isTransfer && l.trip);
        if (transitLegs.length === 0) return;

        for (const l of transitLegs) {
            trip.legs.push({
                id: uid(),
                country: cc,
                dateStr: baseDateStr || new Date().toISOString().slice(0, 10),
                departureTime: l.departureTime,
                arrivalTime: l.arrivalTime,
                durationMinutes: Number(l.durationMinutes) || 0,
                departureStop: { ...l.departureStop },
                arrivalStop: { ...l.arrivalStop },
                trip: { ...l.trip }
            });
        }
        saveTrips();
        if (pickingForPlanner) {
            pickingForPlanner = false;
            setMode('planner');
        } else if (activeMode === 'planner') {
            renderPlanner();
        }
    }

    function openRealSearchForNextLeg() {
        const trip = getActiveTrip();
        pickingForPlanner = true;
        setMode('search');

        if (typeof window.OpenTransitSearchPrefill === 'function') {
            if (trip.legs.length > 0) {
                const last = trip.legs[trip.legs.length - 1];
                const arrMin = parseLegEpochMin(last.dateStr, last.arrivalTime);
                const depIso = arrMin !== null ? epochMinToLocalIso(arrMin + 5) : null;
                window.OpenTransitSearchPrefill({
                    fromStop: last.arrivalStop,
                    departureIso: depIso,
                    country: last.country || 'cz'
                });
            } else {
                window.OpenTransitSearchPrefill({});
            }
        }
    }

    function extractShareCode(raw) {
        const s = (raw || '').trim();
        if (!s) return '';
        try {
            if (s.includes('trip=')) {
                const u = new URL(s.startsWith('http') ? s : `https://x/${s}`);
                return (u.searchParams.get('trip') || '').trim();
            }
        } catch { /* ignore */ }
        return s.replace(/[^a-zA-Z0-9_-]/g, '');
    }

    async function importSharedByCode(rawInput) {
        const code = extractShareCode(rawInput);
        if (!code) return false;
        try {
            const res = await fetch(`/api/shared-trips/${encodeURIComponent(code)}`);
            if (!res.ok) return false;
            const data = await res.json();
            if (!data || !Array.isArray(data.legs) || data.legs.length === 0) return false;
            const imported = {
                id: uid(),
                name: (data.name || L('Importovaná cesta', 'Imported Trip')).trim(),
                legs: data.legs.map(l => ({ ...l, id: uid() }))
            };
            trips.unshift(imported);
            activeTripId = imported.id;
            pendingSharedTrip = null;
            shareToastMsg = L(`Cesta „${imported.name}“ byla importována!`, `Imported "${imported.name}"!`);
            saveTrips();
            setMode('planner');
            setTimeout(() => { shareToastMsg = ''; if (activeMode === 'planner') renderPlanner(); }, 3500);
            return true;
        } catch {
            return false;
        }
    }

    async function shareActiveTrip() {
        const trip = getActiveTrip();
        if (trip.legs.length === 0) return;
        try {
            const res = await fetch('/api/shared-trips', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ name: trip.name, legs: trip.legs })
            });
            if (!res.ok) throw new Error();
            const data = await res.json();
            const shareUrl = `${window.location.origin}/?trip=${encodeURIComponent(data.id)}`;
            if (navigator.clipboard && navigator.clipboard.writeText) {
                await navigator.clipboard.writeText(shareUrl);
                shareToastMsg = L(`Odkaz zkopírován: ${shareUrl}`, `Link copied: ${shareUrl}`);
            } else {
                window.prompt(L('Zkopíruj odkaz ke sdílení:', 'Copy share link:'), shareUrl);
                shareToastMsg = L(`Sdílecí odkaz připraven (${data.id})`, `Share link ready (${data.id})`);
            }
            renderPlanner();
            setTimeout(() => { shareToastMsg = ''; if (activeMode === 'planner') renderPlanner(); }, 5000);
        } catch {
            shareToastMsg = L('Nepodařilo se vytvořit sdílecí odkaz.', 'Could not create share link.');
            renderPlanner();
        }
    }

    function renderPlanner() {
        const trip = getActiveTrip();
        const legs = trip.legs;

        let totalSpanText = '';
        if (legs.length > 0) {
            const firstStart = parseLegEpochMin(legs[0].dateStr, legs[0].departureTime);
            const lastEnd = parseLegEpochMin(legs[legs.length - 1].dateStr, legs[legs.length - 1].arrivalTime);
            if (firstStart !== null && lastEnd !== null && lastEnd >= firstStart) {
                totalSpanText = formatDuration(lastEnd - firstStart);
            }
        }
        const countryBadges = [...new Set(legs.map(l => (l.country || 'cz').toUpperCase()))].join(' → ');

        const tripOptionsHtml = trips.map(tr =>
            `<option value="${escapeHtml(tr.id)}"${tr.id === trip.id ? ' selected' : ''}>${escapeHtml(tr.name)} (${tr.legs.length})</option>`
        ).join('');

        const pendingImportHtml = pendingSharedTrip ? `
            <div class="planner-import-banner card">
                <div class="planner-import-info">
                    <strong>${escapeHtml(L('Sdílená cesta k importu:', 'Shared trip ready to import:'))} ${escapeHtml(pendingSharedTrip.name)}</strong>
                    <span>${escapeHtml(L(`${pendingSharedTrip.legs.length} spojů`, `${pendingSharedTrip.legs.length} legs`))}</span>
                </div>
                <div class="planner-import-actions">
                    <button type="button" id="planner-confirm-import" class="btn-primary planner-sm-btn">${escapeHtml(L('Importovat', 'Import'))}</button>
                    <button type="button" id="planner-dismiss-import" class="btn-secondary planner-sm-btn">${escapeHtml(L('Zavřít', 'Dismiss'))}</button>
                </div>
            </div>
        ` : '';

        const toastHtml = shareToastMsg
            ? `<div class="planner-share-toast">${escapeHtml(shareToastMsg)}</div>`
            : '';

        let timelineHtml = '';
        if (legs.length === 0) {
            timelineHtml = `
                <div class="planner-empty">
                    ${ci('route', 'planner-empty-icon')}
                    <div class="planner-empty-title">${escapeHtml(L('Tato cesta je zatím prázdná', 'This trip has no connections yet'))}</div>
                    <div class="planner-empty-sub">${escapeHtml(L('Klikni na tlačítko níže — otevře se klasické vyhledávání předvyplněné pro tvůj další spoj.', 'Click the button below to use the normal search bar pre-filled for your next leg.'))}</div>
                </div>
            `;
        } else {
            const chunks = [];
            for (let i = 0; i < legs.length; i++) {
                const l = legs[i];
                if (i > 0) {
                    const prev = legs[i - 1];
                    const prevArr = parseLegEpochMin(prev.dateStr, prev.arrivalTime);
                    const curDep = parseLegEpochMin(l.dateStr, l.departureTime);
                    const diffMin = (prevArr !== null && curDep !== null) ? (curDep - prevArr) : null;
                    const countrySwitch = prev.country !== l.country
                        ? `<span class="planner-switch-pill">${escapeHtml((prev.country || 'cz').toUpperCase())} → ${escapeHtml((l.country || 'cz').toUpperCase())}</span>`
                        : '';
                    let statusCls = '';
                    let timeLbl = '';
                    if (diffMin !== null) {
                        if (diffMin < 0) {
                            statusCls = ' danger';
                            timeLbl = L(`Nestíhá se (−${formatDuration(Math.abs(diffMin))})`, `Missed by ${formatDuration(Math.abs(diffMin))}`);
                        } else if (diffMin < 5) {
                            statusCls = ' tight';
                            timeLbl = L(`Těsný přestup: ${formatDuration(diffMin)}`, `Tight transfer: ${formatDuration(diffMin)}`);
                        } else {
                            timeLbl = L(`Přestup ${formatDuration(diffMin)}`, `${formatDuration(diffMin)} layover`);
                        }
                    }
                    const sameName = (prev.arrivalStop?.name || '').toLowerCase() === (l.departureStop?.name || '').toLowerCase();
                    let stopNote = '';
                    if (!sameName) {
                        const distM = haversineMeters(prev.arrivalStop?.latitude, prev.arrivalStop?.longitude, l.departureStop?.latitude, l.departureStop?.longitude);
                        const distTxt = distM !== null ? (distM >= 1000 ? ` (${(distM / 1000).toFixed(1)} km)` : ` (${Math.round(distM)} m)`) : '';
                        stopNote = `<span class="planner-layover-walk">${escapeHtml(prev.arrivalStop?.name || '')} → ${escapeHtml(l.departureStop?.name || '')}${escapeHtml(distTxt)}</span>`;
                    }
                    chunks.push(`
                        <div class="planner-layover${statusCls}">
                            <span class="planner-layover-dot"></span>
                            <span class="planner-layover-text">${escapeHtml(timeLbl || L('Přestup', 'Transfer'))}</span>
                            ${countrySwitch}
                            ${stopNote}
                        </div>
                    `);
                }

                const countryTag = `<span class="planner-country-tag">${escapeHtml((l.country || 'cz').toUpperCase())}</span>`;
                const extraRight = `
                    <span class="planner-leg-date">${escapeHtml(formatShortDate(l.dateStr))}</span>
                    <button type="button" class="planner-leg-del" data-del-idx="${i}" title="${escapeHtml(L('Odebrat spoj', 'Remove connection'))}" aria-label="${escapeHtml(L('Odebrat spoj', 'Remove connection'))}">
                        <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-close"></use></svg>
                    </button>
                `;
                const legCardHtml = window.OpenTransitLegCard
                    ? window.OpenTransitLegCard.renderHtml(l, {
                        journeyIdx: 0,
                        legIdx: i,
                        country: l.country || 'cz',
                        extraLeftHtml: countryTag,
                        extraRightHtml: extraRight
                    })
                    : '';
                chunks.push(`
                    <div class="planner-leg-wrap" draggable="true" data-leg-idx="${i}" data-leg-id="${escapeHtml(l.id)}">
                        <div class="planner-drag-handle" title="${escapeHtml(L('Přetáhni pro změnu pořadí', 'Drag to reorder'))}" aria-label="${escapeHtml(L('Přetáhni pro změnu pořadí', 'Drag to reorder'))}">
                            <span></span><span></span><span></span>
                        </div>
                        <div class="planner-leg-card-slot">${legCardHtml}</div>
                    </div>
                `);
            }
            timelineHtml = `<div class="planner-timeline" id="planner-timeline">${chunks.join('')}</div>`;
        }

        plannerSection.innerHTML = `
            ${pendingImportHtml}
            <div class="card planner-header-card">
                <div class="planner-header-top">
                    <div class="planner-trip-select-wrap">
                        <select id="planner-trip-select" class="planner-trip-select" aria-label="${escapeHtml(L('Vybrat cestu', 'Select trip'))}">${tripOptionsHtml}</select>
                        <input id="planner-trip-name" class="planner-trip-name-input" type="text" value="${escapeHtml(trip.name)}" placeholder="${escapeHtml(L('Název cesty', 'Trip name'))}" maxlength="60">
                    </div>
                    <div class="planner-header-actions">
                        <button type="button" id="planner-new-btn" class="btn-secondary planner-sm-btn">
                            <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-plus"></use></svg>
                            <span>${escapeHtml(L('Nová', 'New'))}</span>
                        </button>
                        ${legs.length > 0 ? `
                        <button type="button" id="planner-share-btn" class="btn-secondary planner-sm-btn" title="${escapeHtml(L('Sdílet odkazem', 'Share by link'))}">
                            <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-share"></use></svg>
                            <span>${escapeHtml(L('Sdílet', 'Share'))}</span>
                        </button>` : ''}
                        <button type="button" id="planner-import-btn" class="btn-secondary planner-sm-btn" title="${escapeHtml(L('Importovat z odkazu', 'Import from link'))}">
                            <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-download"></use></svg>
                            <span>${escapeHtml(L('Import', 'Import'))}</span>
                        </button>
                        ${legs.length > 0 ? `
                        <button type="button" id="planner-map-btn" class="map-btn">
                            <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-map"></use></svg>
                            <span>${escapeHtml(t('map_btn'))}</span>
                        </button>` : ''}
                        <button type="button" id="planner-del-trip-btn" class="btn-secondary planner-sm-btn danger" title="${escapeHtml(L('Smazat cestu', 'Delete trip'))}">
                            <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-trash"></use></svg>
                        </button>
                    </div>
                </div>
                <div class="planner-summary-bar">
                    <span>${escapeHtml(L(`${legs.length} spojů`, `${legs.length} legs`))}${totalSpanText ? ` • ${escapeHtml(totalSpanText)}` : ''}${countryBadges ? ` • ${escapeHtml(countryBadges)}` : ''}</span>
                    ${legs.length > 1 ? `<span class="planner-drag-hint">${escapeHtml(L('Tažením karty změníš pořadí', 'Drag cards to reorder'))}</span>` : ''}
                </div>
                ${toastHtml}
            </div>

            ${timelineHtml}

            <div class="planner-add-bar">
                <button type="button" id="planner-open-search" class="btn-primary planner-add-leg-btn">
                    <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-plus"></use></svg>
                    <span>${escapeHtml(legs.length > 0 ? L(`Přidat další spoj (z ${legs[legs.length - 1].arrivalStop?.name || ''})`, `Add next leg (from ${legs[legs.length - 1].arrivalStop?.name || ''})`) : L('Přidat první spoj', 'Add first connection'))}</span>
                </button>
            </div>
        `;

        wirePlannerEvents();
    }

    function wirePlannerEvents() {
        const trip = getActiveTrip();

        document.getElementById('planner-confirm-import')?.addEventListener('click', () => {
            if (!pendingSharedTrip) return;
            const imported = {
                id: uid(),
                name: pendingSharedTrip.name || L('Importovaná cesta', 'Imported Trip'),
                legs: pendingSharedTrip.legs.map(l => ({ ...l, id: uid() }))
            };
            trips.unshift(imported);
            activeTripId = imported.id;
            pendingSharedTrip = null;
            shareToastMsg = L(`Cesta „${imported.name}“ byla importována!`, `Imported "${imported.name}"!`);
            saveTrips();
            renderPlanner();
            setTimeout(() => { shareToastMsg = ''; if (activeMode === 'planner') renderPlanner(); }, 3500);
        });

        document.getElementById('planner-dismiss-import')?.addEventListener('click', () => {
            pendingSharedTrip = null;
            renderPlanner();
        });

        document.getElementById('planner-trip-select')?.addEventListener('change', e => {
            activeTripId = e.target.value;
            saveTrips();
            renderPlanner();
        });

        document.getElementById('planner-trip-name')?.addEventListener('change', e => {
            const v = e.target.value.trim();
            if (v) {
                trip.name = v;
                saveTrips();
                renderPlanner();
            }
        });

        document.getElementById('planner-new-btn')?.addEventListener('click', () => {
            const nt = { id: uid(), name: L(`Cesta ${trips.length + 1}`, `Trip ${trips.length + 1}`), legs: [] };
            trips.unshift(nt);
            activeTripId = nt.id;
            saveTrips();
            renderPlanner();
        });

        document.getElementById('planner-share-btn')?.addEventListener('click', shareActiveTrip);

        document.getElementById('planner-import-btn')?.addEventListener('click', async () => {
            const input = window.prompt(L('Vlož sdílený odkaz nebo kód cesty:', 'Paste shared trip link or code:'));
            if (!input) return;
            const ok = await importSharedByCode(input);
            if (!ok) {
                shareToastMsg = L('Sdílenou cestu se nepodařilo najít.', 'Shared trip not found.');
                renderPlanner();
            }
        });

        document.getElementById('planner-del-trip-btn')?.addEventListener('click', () => {
            if (trips.length <= 1) {
                trip.legs = [];
            } else {
                trips = trips.filter(x => x.id !== trip.id);
                activeTripId = trips[0].id;
            }
            saveTrips();
            renderPlanner();
        });

        document.getElementById('planner-map-btn')?.addEventListener('click', () => {
            if (trip.legs.length === 0 || typeof openJourneyMap !== 'function') return;
            const fakeData = {
                origin: trip.legs[0].departureStop,
                target: trip.legs[trip.legs.length - 1].arrivalStop
            };
            const fakeJourney = {
                departureTime: trip.legs[0].departureTime,
                arrivalTime: trip.legs[trip.legs.length - 1].arrivalTime,
                durationMinutes: trip.legs.reduce((a, b) => a + (b.durationMinutes || 0), 0),
                legs: trip.legs.map(l => ({ ...l, isTransfer: false }))
            };
            openJourneyMap(fakeData, fakeJourney);
        });

        document.getElementById('planner-open-search')?.addEventListener('click', openRealSearchForNextLeg);

        plannerSection.querySelectorAll('.planner-leg-del').forEach(btn => {
            btn.addEventListener('click', e => {
                e.stopPropagation();
                const idx = Number(btn.dataset.delIdx);
                trip.legs.splice(idx, 1);
                saveTrips();
                renderPlanner();
            });
        });

        if (window.OpenTransitLegCard) {
            window.OpenTransitLegCard.wireContainer(plannerSection, (_jIdx, lIdx) => trip.legs[lIdx]);
        }

        // Drag & Drop Reordering
        const cards = plannerSection.querySelectorAll('.planner-leg-wrap');
        cards.forEach(card => {
            card.addEventListener('dragstart', e => {
                dragFromIdx = Number(card.dataset.legIdx);
                card.classList.add('dragging');
                e.dataTransfer.effectAllowed = 'move';
                try { e.dataTransfer.setData('text/plain', String(dragFromIdx)); } catch { /* ignore */ }
            });

            card.addEventListener('dragend', () => {
                dragFromIdx = null;
                cards.forEach(c => c.classList.remove('dragging', 'drag-over-top', 'drag-over-bottom'));
            });

            card.addEventListener('dragover', e => {
                e.preventDefault();
                if (dragFromIdx === null) return;
                const targetIdx = Number(card.dataset.legIdx);
                if (targetIdx === dragFromIdx) return;
                const rect = card.getBoundingClientRect();
                const isTopHalf = (e.clientY - rect.top) < rect.height / 2;
                cards.forEach(c => c.classList.remove('drag-over-top', 'drag-over-bottom'));
                card.classList.add(isTopHalf ? 'drag-over-top' : 'drag-over-bottom');
            });

            card.addEventListener('dragleave', () => {
                card.classList.remove('drag-over-top', 'drag-over-bottom');
            });

            card.addEventListener('drop', e => {
                e.preventDefault();
                if (dragFromIdx === null) return;
                let targetIdx = Number(card.dataset.legIdx);
                const rect = card.getBoundingClientRect();
                const isTopHalf = (e.clientY - rect.top) < rect.height / 2;
                if (!isTopHalf) targetIdx += 1;
                if (dragFromIdx < targetIdx) targetIdx -= 1;
                if (targetIdx !== dragFromIdx && targetIdx >= 0 && targetIdx < trip.legs.length) {
                    const [moved] = trip.legs.splice(dragFromIdx, 1);
                    trip.legs.splice(targetIdx, 0, moved);
                    saveTrips();
                    renderPlanner();
                }
            });
        });
    }

    // Check URL for ?trip=<id> shared trip link on startup
    async function checkIncomingSharedTrip() {
        const params = new URLSearchParams(window.location.search);
        const code = params.get('trip');
        if (!code) return;
        try {
            const res = await fetch(`/api/shared-trips/${encodeURIComponent(code)}`);
            if (!res.ok) return;
            const data = await res.json();
            if (data && Array.isArray(data.legs) && data.legs.length > 0) {
                pendingSharedTrip = { id: code, name: data.name || L('Sdílená cesta', 'Shared Trip'), legs: data.legs };
                setMode('planner');
            }
        } catch { /* ignore */ }
    }

    updateTabBadge();
    checkIncomingSharedTrip();

    window.OpenTransitPlanner = {
        addJourney: addJourneyToTrip,
        open: () => setMode('planner'),
        refresh: () => {
            updateTabBadge();
            renderPickingBanner();
            if (activeMode === 'planner') renderPlanner();
        }
    };
})();
