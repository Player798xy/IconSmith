/**
 * IconSmith — Showcase Interactivity, Real Render Strip Wiring & GitHub URL Resolver
 * Pure vanilla JS (ES2020+, zero dependencies).
 */
(function () {
  'use strict';

  // Fallback GitHub repository slug ("owner/repo") used when viewing locally or on a custom domain.
  // When hosted on https://<user>.github.io/<repo>/, the URL is resolved automatically below.
  const GITHUB_REPO = 'Player798xy/IconSmith';
  const RENDERS_DIR = 'assets/renders';
  const TILE_SIZE = 192;

  const APPS = {
    camera: { slot: 0, label: 'Camera', packageName: 'com.example.camera' },
    music: { slot: 1, label: 'Music', packageName: 'com.example.music' },
    compass: { slot: 2, label: 'Compass', packageName: 'com.example.compass' },
    calendar: { slot: 3, label: 'Calendar', packageName: 'com.example.calendar' },
    messages: { slot: 4, label: 'Messages', packageName: 'com.example.messages' },
    arcade: { slot: 5, label: 'Arcade', packageName: 'com.example.arcade' },
  };

  const LAUNCHER_GUIDES = {
    samsung: [
      {
        num: '01',
        title: 'Build & install pack',
        description: 'Tap Build in the bottom bar to compile and install IconSmith Auto Pack on your phone.',
      },
      {
        num: '02',
        title: 'Open Good Lock \u2192 Theme Park',
        description: 'Choose Icon \u2192 Create New \u2192 Iconpack \u2192 select IconSmith Auto Pack.',
      },
      {
        num: '03',
        title: 'Avoid double frames',
        description: 'Set Shape to None in Theme Park or turn on the Theme Park preset in IconSmith.',
      },
      {
        num: '04',
        title: 'Save & apply',
        description: 'Tap Save in Theme Park and Apply to update your Samsung home screen.',
      },
    ],
    pixel: [
      {
        num: '01',
        title: 'Build & install pack',
        description: 'Tap Build in the bottom bar to compile and install IconSmith Auto Pack on your Pixel.',
      },
      {
        num: '02',
        title: 'Use a compatible launcher',
        description: 'Stock Pixel Launcher only uses system Monet icons; open Lawnchair, Nova, or Niagara \u2192 Icon Pack \u2192 IconSmith Auto Pack.',
      },
      {
        num: '03',
        title: 'Pin shortcuts on stock Pixel',
        description: 'To stay on stock Pixel Launcher, open any app card in IconSmith and tap Pin icon to place styled shortcuts.',
      },
      {
        num: '04',
        title: 'Or export 512px PNGs',
        description: 'Tap Save PNG in the App Inspector whenever you want crisp 512px assets for manual shortcut tools.',
      },
    ],
    xiaomi: [
      {
        num: '01',
        title: 'Build & install pack',
        description: 'Tap Build in the bottom bar to compile and install IconSmith Auto Pack on your device.',
      },
      {
        num: '02',
        title: 'POCO Launcher settings',
        description: 'On POCO Launcher, open Settings \u2192 More \u2192 Icon pack and select IconSmith Auto Pack.',
      },
      {
        num: '03',
        title: 'HyperOS & MIUI workaround',
        description: 'Stock HyperOS and MIUI launchers restrict third-party APK packs; apply IconSmith Auto Pack in Lawnchair, Nova, or Smart Launcher.',
      },
      {
        num: '04',
        title: 'Pin individual shortcuts',
        description: 'On stock Xiaomi Home, tap any app card \u2192 Pin icon to place styled shortcuts directly on your home screen.',
      },
    ],
    motorola: [
      {
        num: '01',
        title: 'Build & install pack',
        description: 'Tap Build in the bottom bar to compile and install IconSmith Auto Pack.',
      },
      {
        num: '02',
        title: 'Apply with a custom launcher',
        description: 'Stock Moto App Launcher has limited APK icon-pack support; apply IconSmith Auto Pack inside Nova, Lawnchair, or Niagara Launcher.',
      },
      {
        num: '03',
        title: 'Hello UI & My UX shortcuts',
        description: 'To keep the stock Motorola home screen, open any app card in IconSmith \u2192 Pin icon for styled shortcuts.',
      },
      {
        num: '04',
        title: 'Export ZIP or PNGs',
        description: 'Use Export ZIP or Save PNG anytime to share your rendered icon set across devices.',
      },
    ],
    huawei: [
      {
        num: '01',
        title: 'Build & install pack',
        description: 'Tap Build in the bottom bar to compile and install IconSmith Auto Pack.',
      },
      {
        num: '02',
        title: 'EMUI & HarmonyOS note',
        description: 'Stock EMUI and HarmonyOS Themes use .hwt bundles rather than Android APK icon packs.',
      },
      {
        num: '03',
        title: 'Apply via custom launcher',
        description: 'Open Nova, Niagara, or Lawnchair Launcher \u2192 Icon Pack \u2192 select IconSmith Auto Pack.',
      },
      {
        num: '04',
        title: 'Pin icons or save PNGs',
        description: 'On stock EMUI or HarmonyOS, open any app card \u2192 Pin icon or Save PNG for manual placement.',
      },
    ],
    launchers: [
      {
        num: '01',
        title: 'Build & install pack',
        description: 'Tap Build in the bottom bar to compile and install IconSmith Auto Pack on your phone.',
      },
      {
        num: '02',
        title: 'Open Icon Pack settings',
        description: 'In Nova, Niagara, Lawnchair, Smart, Action, or Microsoft Launcher, choose Icon Pack \u2192 IconSmith Auto Pack.',
      },
      {
        num: '03',
        title: 'Per-app manual swap',
        description: 'Long-press any icon on your home screen \u2192 Edit icon \u2192 pick an alternative from IconSmith Auto Pack anytime.',
      },
      {
        num: '04',
        title: 'Export ZIP archive',
        description: 'Tap the ZIP export action in the top bar to package all rendered icons and appfilter.xml for archival or manual import.',
      },
    ],
  };

  const stripCache = new Map();

  function preloadStrip(url) {
    if (!url) return Promise.resolve(null);
    const cached = stripCache.get(url);
    if (cached) return cached;

    const promise = new Promise((resolve) => {
      const img = new Image();
      img.decoding = 'async';
      img.onload = () => resolve(img);
      img.onerror = () => resolve(null);
      img.src = url;
    });
    stripCache.set(url, promise);
    return promise;
  }

  function applySpriteStrip(elements, url, getToken, nextToken) {
    const token = nextToken();
    preloadStrip(url).then(() => {
      if (getToken() !== token) return;
      elements.forEach((el) => {
        el.style.backgroundImage = `url("${url}")`;
      });
    });
  }

  function bindPreloadOnIntent(el, getUrl) {
    if (!el) return;
    const warm = () => {
      const url = getUrl();
      if (url) preloadStrip(url);
    };
    el.addEventListener('pointerenter', warm, { passive: true });
    el.addEventListener('focus', warm, { passive: true });
  }

  function resolveGitHubSlug() {
    const fallbackSlug = GITHUB_REPO.trim().replace(/^\/+|\/+$/g, '');
    try {
      const host = (window.location.hostname || '').toLowerCase();
      if (host.endsWith('.github.io')) {
        const user = host.slice(0, -'.github.io'.length);
        const pathParts = (window.location.pathname || '').split('/').filter(Boolean);
        const repo = pathParts[0] || fallbackSlug.split('/')[1] || 'iconsmith';
        if (user && repo) {
          return `${user}/${repo}`;
        }
      }
    } catch (_) {
      // Ignore location access edge cases and use configured fallback.
    }
    return fallbackSlug;
  }

  function applyGitHubLinks() {
    const slug = resolveGitHubSlug();
    if (!slug) return;
    const repoUrl = `https://github.com/${slug}`;
    const releasesUrl = `${repoUrl}/releases/latest`;

    document.querySelectorAll('[data-gh-repo]').forEach((el) => {
      el.setAttribute('href', repoUrl);
    });
    document.querySelectorAll('[data-gh-releases]').forEach((el) => {
      el.setAttribute('href', releasesUrl);
    });
  }

  function setButtonGroupState(elements, matchValue, attrName) {
    elements.forEach((btn) => {
      const active = btn.getAttribute(attrName) === matchValue;
      btn.classList.toggle('is-active', active);
      btn.setAttribute('aria-pressed', active ? 'true' : 'false');
    });
  }

  function initScreenshotLightbox() {
    const gallery = document.getElementById('shot-gallery');
    const galleryPrev = document.getElementById('gallery-prev');
    const galleryNext = document.getElementById('gallery-next');
    const cards = Array.from(document.querySelectorAll('.shot-card'));
    const lightbox = document.getElementById('shot-lightbox');

    if (gallery && (galleryPrev || galleryNext)) {
      const updateNavButtons = () => {
        const maxScroll = Math.max(0, gallery.scrollWidth - gallery.clientWidth);
        if (galleryPrev) galleryPrev.disabled = gallery.scrollLeft <= 4;
        if (galleryNext) galleryNext.disabled = gallery.scrollLeft >= maxScroll - 4;
      };

      const scrollStep = (dir) => {
        const firstCard = cards[0];
        const cardWidth = firstCard ? firstCard.getBoundingClientRect().width + 18 : 300;
        const multiplier = window.innerWidth > 980 ? 2 : 1;
        gallery.scrollBy({ left: dir * cardWidth * multiplier, behavior: 'smooth' });
      };

      if (galleryPrev) galleryPrev.addEventListener('click', () => scrollStep(-1));
      if (galleryNext) galleryNext.addEventListener('click', () => scrollStep(1));
      gallery.addEventListener('scroll', updateNavButtons, { passive: true });
      window.addEventListener('resize', updateNavButtons, { passive: true });
      updateNavButtons();
    }

    if (cards.length === 0 || !lightbox) return;

    const imgEl = document.getElementById('lightbox-img');
    const titleEl = document.getElementById('lightbox-title');
    const subEl = document.getElementById('lightbox-sub');
    const counterEl = document.getElementById('lightbox-counter');
    const prevBtn = document.getElementById('lightbox-prev');
    const nextBtn = document.getElementById('lightbox-next');
    const closeBtn = document.getElementById('lightbox-close');

    let currentIndex = 0;
    let lastTrigger = null;

    function showIndex(idx) {
      const len = cards.length;
      currentIndex = ((idx % len) + len) % len;
      const card = cards[currentIndex];
      const src = card.getAttribute('data-shot-src') || '';
      const title = card.getAttribute('data-shot-title') || '';
      const sub = card.getAttribute('data-shot-sub') || '';
      const cardImg = card.querySelector('img');
      if (imgEl) {
        imgEl.src = src;
        imgEl.alt = cardImg ? cardImg.alt : title;
      }
      if (titleEl) titleEl.textContent = title;
      if (subEl) subEl.textContent = sub;
      if (counterEl) counterEl.textContent = `${currentIndex + 1} / ${len}`;
    }

    function openAt(idx, trigger) {
      lastTrigger = trigger || null;
      showIndex(idx);
      lightbox.hidden = false;
      document.body.style.overflow = 'hidden';
      if (closeBtn) closeBtn.focus();
    }

    function closeLightbox() {
      if (lightbox.hidden) return;
      lightbox.hidden = true;
      document.body.style.overflow = '';
      if (lastTrigger && typeof lastTrigger.focus === 'function') {
        lastTrigger.focus();
      }
    }

    cards.forEach((card, idx) => {
      card.addEventListener('click', () => openAt(idx, card));
    });

    if (prevBtn) prevBtn.addEventListener('click', () => showIndex(currentIndex - 1));
    if (nextBtn) nextBtn.addEventListener('click', () => showIndex(currentIndex + 1));
    if (closeBtn) closeBtn.addEventListener('click', closeLightbox);

    lightbox.addEventListener('click', (event) => {
      if (event.target === lightbox) {
        closeLightbox();
      }
    });

    document.addEventListener('keydown', (event) => {
      if (lightbox.hidden) return;
      if (event.key === 'Escape') {
        event.preventDefault();
        closeLightbox();
      } else if (event.key === 'ArrowLeft') {
        event.preventDefault();
        showIndex(currentIndex - 1);
      } else if (event.key === 'ArrowRight') {
        event.preventDefault();
        showIndex(currentIndex + 1);
      }
    });
  }

  function initSpecimens() {
    const dotTiles = Array.from(document.querySelectorAll('[data-specimen-dot-tile]'));
    const densityButtons = Array.from(document.querySelectorAll('[data-specimen-density]'));
    let dotToken = 0;

    densityButtons.forEach((btn) => {
      const grid = btn.getAttribute('data-specimen-density');
      const targetUrl = grid ? `${RENDERS_DIR}/dot_density_${grid}.png` : '';
      bindPreloadOnIntent(btn, () => targetUrl);
      btn.addEventListener('click', () => {
        if (!grid) return;
        setButtonGroupState(densityButtons, grid, 'data-specimen-density');
        applySpriteStrip(
          dotTiles,
          targetUrl,
          () => dotToken,
          () => ++dotToken
        );
      });
    });

    const glyphTiles = Array.from(document.querySelectorAll('[data-specimen-glyph-tile]'));
    const glyphClassicToggle = document.getElementById('specimen-glyph-classic');
    let glyphToken = 0;

    if (glyphClassicToggle) {
      const toggleLabel = glyphClassicToggle.closest('label');
      bindPreloadOnIntent(toggleLabel || glyphClassicToggle, () => {
        const nextName = glyphClassicToggle.checked ? 'outline' : 'classic';
        return `${RENDERS_DIR}/glyph_nonsvg_${nextName}.png`;
      });
      glyphClassicToggle.addEventListener('change', () => {
        const variant = glyphClassicToggle.checked ? 'classic' : 'outline';
        const url = `${RENDERS_DIR}/glyph_nonsvg_${variant}.png`;
        applySpriteStrip(
          glyphTiles,
          url,
          () => glyphToken,
          () => ++glyphToken
        );
      });
    }
  }

  function initInspector() {
    const origSprite = document.getElementById('inspector-orig');
    const styledSprite = document.getElementById('inspector-styled');
    if (!origSprite || !styledSprite) return;

    const appTitleEl = document.getElementById('inspector-app-title');
    const appPkgEl = document.getElementById('inspector-app-package');
    const scopeBadgeEl = document.getElementById('inspector-scope-badge');
    const stageEl = document.getElementById('inspector-stage');
    const stageBgBtn = document.getElementById('inspector-stage-bg-toggle');

    const saveBtn = document.getElementById('inspector-save-png');
    const pinBtn = document.getElementById('inspector-pin-icon');
    const resetBtn = document.getElementById('inspector-reset');
    const actionNoteEl = document.getElementById('inspector-action-note');

    const modeButtons = Array.from(document.querySelectorAll('[data-inspector-mode]'));
    const paletteButtons = Array.from(document.querySelectorAll('[data-inspector-palette]'));
    const iconButtons = Array.from(document.querySelectorAll('[data-inspector-icon]'));
    const dotGridButtons = Array.from(document.querySelectorAll('[data-inspector-dot-grid]'));

    const depthCheckbox = document.getElementById('inspector-depth');
    const classicBwCheckbox = document.getElementById('inspector-classic-bw');
    const classicTintCheckbox = document.getElementById('inspector-classic-tint');
    const glyphClassicCheckbox = document.getElementById('inspector-glyph-classic');

    const classicControls = document.getElementById('inspector-classic-controls');
    const dotControls = document.getElementById('inspector-dot-controls');
    const glyphControls = document.getElementById('inspector-glyph-controls');

    const state = {
      iconId: 'music',
      mode: 'glyph_line',
      palette: 'red',
      depth: true,
      classicBw: true,
      classicTint: false,
      dotGrid: '25',
      glyphClassic: false,
      stageBgOverride: null,
    };

    let renderToken = 0;

    function buildInspectorUrl(s) {
      const depthKey = s.depth ? 'depth' : 'flat';
      if (s.mode === 'classic') {
        const fbKey = s.classicTint ? 'tint' : (s.classicBw ? 'bw' : 'color');
        return `${RENDERS_DIR}/insp_classic_${depthKey}_${fbKey}_${s.palette}.png`;
      }
      if (s.mode === 'dot_matrix') {
        return `${RENDERS_DIR}/insp_dot_${depthKey}_${s.dotGrid}_${s.palette}.png`;
      }
      const glyphKey = s.glyphClassic ? 'classic' : 'outline';
      return `${RENDERS_DIR}/insp_glyph_${depthKey}_${glyphKey}_${s.palette}.png`;
    }

    function isCustomState() {
      return (
        state.mode !== 'classic' ||
        state.palette !== 'black' ||
        state.depth !== false ||
        state.classicBw !== true ||
        state.classicTint !== false
      );
    }

    function isLightStage() {
      if (state.stageBgOverride !== null) {
        return state.stageBgOverride === 'light';
      }
      return state.palette === 'white';
    }

    function showActionNote(message) {
      if (!actionNoteEl) return;
      if (!message) {
        actionNoteEl.hidden = true;
        actionNoteEl.textContent = '';
      } else {
        actionNoteEl.textContent = message;
        actionNoteEl.hidden = false;
      }
    }

    function syncUi() {
      const appMeta = APPS[state.iconId] || APPS.camera;
      if (appTitleEl) appTitleEl.textContent = appMeta.label;
      if (appPkgEl) appPkgEl.textContent = appMeta.packageName;

      origSprite.style.setProperty('--slot', String(appMeta.slot));
      styledSprite.style.setProperty('--slot', String(appMeta.slot));
      origSprite.setAttribute('aria-label', `${appMeta.label} original app icon`);
      styledSprite.setAttribute('aria-label', `${appMeta.label} styled app icon`);

      const custom = isCustomState();
      if (scopeBadgeEl) {
        scopeBadgeEl.textContent = custom ? 'Custom' : 'Global';
        scopeBadgeEl.classList.toggle('is-custom', custom);
      }
      if (resetBtn) {
        resetBtn.disabled = !custom;
      }

      const lightStage = isLightStage();
      if (stageEl) {
        stageEl.setAttribute('data-stage-bg', lightStage ? 'light' : 'dark');
      }
      if (stageBgBtn) {
        stageBgBtn.textContent = lightStage ? 'Light bg' : 'Dark bg';
        stageBgBtn.setAttribute('aria-pressed', lightStage ? 'true' : 'false');
      }

      setButtonGroupState(iconButtons, state.iconId, 'data-inspector-icon');
      setButtonGroupState(modeButtons, state.mode, 'data-inspector-mode');
      setButtonGroupState(paletteButtons, state.palette, 'data-inspector-palette');
      setButtonGroupState(dotGridButtons, state.dotGrid, 'data-inspector-dot-grid');

      if (depthCheckbox) depthCheckbox.checked = state.depth;
      if (classicBwCheckbox) classicBwCheckbox.checked = state.classicBw;
      if (classicTintCheckbox) classicTintCheckbox.checked = state.classicTint;
      if (glyphClassicCheckbox) glyphClassicCheckbox.checked = state.glyphClassic;

      if (classicControls) classicControls.hidden = state.mode !== 'classic';
      if (dotControls) dotControls.hidden = state.mode !== 'dot_matrix';
      if (glyphControls) glyphControls.hidden = state.mode !== 'glyph_line';

      const url = buildInspectorUrl(state);
      applySpriteStrip(
        [styledSprite],
        url,
        () => renderToken,
        () => ++renderToken
      );
    }

    iconButtons.forEach((btn) => {
      btn.addEventListener('click', () => {
        const iconId = btn.getAttribute('data-inspector-icon');
        if (!iconId || !APPS[iconId]) return;
        state.iconId = iconId;
        showActionNote('');
        syncUi();
      });
    });

    modeButtons.forEach((btn) => {
      const mode = btn.getAttribute('data-inspector-mode');
      bindPreloadOnIntent(btn, () => mode && buildInspectorUrl({ ...state, mode }));
      btn.addEventListener('click', () => {
        if (!mode || state.mode === mode) return;
        state.mode = mode;
        syncUi();
      });
    });

    paletteButtons.forEach((btn) => {
      const palette = btn.getAttribute('data-inspector-palette');
      bindPreloadOnIntent(btn, () => palette && buildInspectorUrl({ ...state, palette }));
      btn.addEventListener('click', () => {
        if (!palette || state.palette === palette) return;
        state.palette = palette;
        syncUi();
      });
    });

    if (depthCheckbox) {
      const row = depthCheckbox.closest('label');
      bindPreloadOnIntent(row || depthCheckbox, () =>
        buildInspectorUrl({ ...state, depth: !depthCheckbox.checked })
      );
      depthCheckbox.addEventListener('change', () => {
        state.depth = Boolean(depthCheckbox.checked);
        syncUi();
      });
    }

    if (classicBwCheckbox) {
      const row = classicBwCheckbox.closest('label');
      bindPreloadOnIntent(row || classicBwCheckbox, () => {
        const nextBw = !classicBwCheckbox.checked;
        return buildInspectorUrl({
          ...state,
          classicBw: nextBw,
          classicTint: nextBw ? state.classicTint : false,
        });
      });
      classicBwCheckbox.addEventListener('change', () => {
        state.classicBw = Boolean(classicBwCheckbox.checked);
        if (!state.classicBw) {
          state.classicTint = false;
        }
        syncUi();
      });
    }

    if (classicTintCheckbox) {
      const row = classicTintCheckbox.closest('label');
      bindPreloadOnIntent(row || classicTintCheckbox, () => {
        const nextTint = !classicTintCheckbox.checked;
        return buildInspectorUrl({
          ...state,
          classicTint: nextTint,
          classicBw: nextTint ? true : state.classicBw,
        });
      });
      classicTintCheckbox.addEventListener('change', () => {
        state.classicTint = Boolean(classicTintCheckbox.checked);
        if (state.classicTint) {
          state.classicBw = true;
        }
        syncUi();
      });
    }

    dotGridButtons.forEach((btn) => {
      const grid = btn.getAttribute('data-inspector-dot-grid');
      bindPreloadOnIntent(btn, () => grid && buildInspectorUrl({ ...state, dotGrid: grid }));
      btn.addEventListener('click', () => {
        if (!grid || state.dotGrid === grid) return;
        state.dotGrid = grid;
        syncUi();
      });
    });

    if (glyphClassicCheckbox) {
      const row = glyphClassicCheckbox.closest('label');
      bindPreloadOnIntent(row || glyphClassicCheckbox, () =>
        buildInspectorUrl({ ...state, glyphClassic: !glyphClassicCheckbox.checked })
      );
      glyphClassicCheckbox.addEventListener('change', () => {
        state.glyphClassic = Boolean(glyphClassicCheckbox.checked);
        syncUi();
      });
    }

    function toggleStageBackground() {
      state.stageBgOverride = isLightStage() ? 'dark' : 'light';
      syncUi();
    }

    if (stageBgBtn) {
      stageBgBtn.addEventListener('click', (event) => {
        event.stopPropagation();
        toggleStageBackground();
      });
    }

    if (stageEl) {
      stageEl.addEventListener('click', (event) => {
        if (event.target === stageBgBtn) return;
        toggleStageBackground();
      });
    }

    if (saveBtn) {
      saveBtn.addEventListener('click', () => {
        const appMeta = APPS[state.iconId] || APPS.camera;
        const url = buildInspectorUrl(state);
        const img = new Image();
        img.crossOrigin = 'anonymous';
        img.onload = () => {
          try {
            const canvas = document.createElement('canvas');
            canvas.width = TILE_SIZE;
            canvas.height = TILE_SIZE;
            const ctx = canvas.getContext('2d');
            if (!ctx) {
              showActionNote('Canvas export is unavailable in this browser.');
              return;
            }
            ctx.drawImage(
              img,
              appMeta.slot * TILE_SIZE,
              0,
              TILE_SIZE,
              TILE_SIZE,
              0,
              0,
              TILE_SIZE,
              TILE_SIZE
            );
            canvas.toBlob((blob) => {
              if (!blob) {
                showActionNote('Could not encode PNG output.');
                return;
              }
              const objectUrl = URL.createObjectURL(blob);
              const link = document.createElement('a');
              link.href = objectUrl;
              link.download = `iconsmith-${state.iconId}.png`;
              document.body.appendChild(link);
              link.click();
              link.remove();
              setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
              showActionNote(`Exported iconsmith-${state.iconId}.png (192x192).`);
            }, 'image/png');
          } catch (_) {
            showActionNote('PNG export requires serving over HTTP(S) rather than file://.');
          }
        };
        img.onerror = () => {
          showActionNote('Could not load rendered strip for export.');
        };
        img.src = url;
      });
    }

    if (pinBtn) {
      pinBtn.addEventListener('click', () => {
        showActionNote('Home screen shortcut pinning runs on Android inside IconSmith.');
      });
    }

    if (resetBtn) {
      resetBtn.addEventListener('click', () => {
        state.mode = 'classic';
        state.palette = 'black';
        state.depth = false;
        state.classicBw = true;
        state.classicTint = false;
        state.dotGrid = '25';
        state.glyphClassic = false;
        state.stageBgOverride = null;
        showActionNote('');
        syncUi();
      });
    }

    preloadStrip(buildInspectorUrl(state));
    syncUi();
  }

  function initLauncherGuide() {
    const tabs = Array.from(document.querySelectorAll('[data-launcher-tab]'));
    const panel = document.getElementById('launcher-steps-panel');
    if (tabs.length === 0 || !panel) return;

    function renderSteps(key) {
      const steps = LAUNCHER_GUIDES[key] || LAUNCHER_GUIDES.samsung;
      const list = document.createElement('ol');
      list.className = 'launcher-steps';

      steps.forEach((step) => {
        const li = document.createElement('li');
        li.className = 'launcher-step';

        const numSpan = document.createElement('span');
        numSpan.className = 'step-num mono-tag';
        numSpan.textContent = step.num;

        const copyDiv = document.createElement('div');
        copyDiv.className = 'step-copy';

        const h4 = document.createElement('h4');
        h4.textContent = step.title;

        const p = document.createElement('p');
        p.textContent = step.description;

        copyDiv.appendChild(h4);
        copyDiv.appendChild(p);
        li.appendChild(numSpan);
        li.appendChild(copyDiv);
        list.appendChild(li);
      });

      panel.replaceChildren(list);
    }

    function activateTab(targetTab, focusTab) {
      const key = targetTab.getAttribute('data-launcher-tab');
      if (!key) return;
      tabs.forEach((tab) => {
        const selected = tab === targetTab;
        tab.classList.toggle('is-active', selected);
        tab.setAttribute('aria-selected', selected ? 'true' : 'false');
        tab.setAttribute('tabindex', selected ? '0' : '-1');
      });
      renderSteps(key);
      if (focusTab) {
        targetTab.focus();
      }
    }

    tabs.forEach((tab, index) => {
      const initiallySelected = tab.getAttribute('aria-selected') === 'true' || tab.classList.contains('is-active');
      tab.setAttribute('tabindex', initiallySelected ? '0' : '-1');

      tab.addEventListener('click', () => {
        activateTab(tab, false);
      });

      tab.addEventListener('keydown', (event) => {
        let nextIndex = -1;
        if (event.key === 'ArrowRight') {
          nextIndex = (index + 1) % tabs.length;
        } else if (event.key === 'ArrowLeft') {
          nextIndex = (index - 1 + tabs.length) % tabs.length;
        } else if (event.key === 'Home') {
          nextIndex = 0;
        } else if (event.key === 'End') {
          nextIndex = tabs.length - 1;
        }
        if (nextIndex >= 0) {
          event.preventDefault();
          activateTab(tabs[nextIndex], true);
        }
      });
    });
  }

  function initOptionalMediaSlots() {
    const slots = Array.from(document.querySelectorAll('[data-media-slot]'));
    slots.forEach((slot) => {
      // Only mount drop-in media when explicitly configured via data-media-src,
      // avoiding speculative 404 network requests when custom captures are absent.
      const mediaSrc = (slot.getAttribute('data-media-src') || '').trim();
      if (!mediaSrc) {
        slot.hidden = true;
        return;
      }

      const isVideo = /\.(mp4|webm|mov)(\?.*)?$/i.test(mediaSrc);
      if (isVideo) {
        const video = document.createElement('video');
        video.src = mediaSrc;
        video.autoplay = true;
        video.loop = true;
        video.muted = true;
        video.playsInline = true;
        video.setAttribute('aria-label', 'IconSmith live demonstration');
        video.addEventListener('loadeddata', () => {
          slot.hidden = false;
        });
        video.addEventListener('error', () => {
          slot.hidden = true;
          slot.replaceChildren();
        });
        slot.replaceChildren(video);
        return;
      }

      const img = document.createElement('img');
      img.src = mediaSrc;
      img.alt = 'IconSmith preview';
      img.loading = 'lazy';
      img.addEventListener('load', () => {
        slot.hidden = false;
      });
      img.addEventListener('error', () => {
        slot.hidden = true;
        slot.replaceChildren();
      });
      slot.replaceChildren(img);
    });
  }

  function initScrollReveal() {
    const revealEls = Array.from(document.querySelectorAll('.reveal'));
    if (revealEls.length === 0) return;

    const prefersReduced =
      typeof window.matchMedia === 'function' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    if (prefersReduced || typeof window.IntersectionObserver !== 'function') {
      revealEls.forEach((el) => el.classList.add('is-visible'));
      return;
    }

    document.documentElement.classList.add('js-reveal-ready');

    const observer = new IntersectionObserver(
      (entries, obs) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-visible');
            obs.unobserve(entry.target);
          }
        });
      },
      {
        threshold: 0.1,
        rootMargin: '0px 0px -32px 0px',
      }
    );

    revealEls.forEach((el) => observer.observe(el));
  }

  function init() {
    applyGitHubLinks();
    initScrollReveal();
    initLauncherGuide();
    initOptionalMediaSlots();
    initScreenshotLightbox();
    initSpecimens();
    initInspector();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
