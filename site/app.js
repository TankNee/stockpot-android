/* Stockpot landing page — theme, language, motion and live release info. */
(() => {
  'use strict';

  const root = document.documentElement;
  const store = {
    get(key) { try { return localStorage.getItem(key); } catch (e) { return null; } },
    set(key, value) { try { localStorage.setItem(key, value); } catch (e) { /* ignore */ } },
  };

  /* ------------------------------ i18n ------------------------------ */

  const I18N = {
    zh: {
      'meta.title': 'Stockpot — 把每一笔，记得明明白白',
      'meta.desc': 'Stockpot 是一本本地优先的私人账本：不登录也能记，账本安静地躺在你自己的 SQLite 里；需要同步时，再交给自己的服务器。',
      'a11y.theme': '切换深浅色',

      'nav.features': '功能',
      'nav.design': '设计',
      'nav.gallery': '界面',
      'nav.download': '下载',
      'nav.cta': '下载',

      'hero.eyebrow': 'Stockpot · 个人记账与资产管理',
      'hero.line1': '把每一笔，',
      'hero.line2': '记得明明白白',
      'hero.dot': '。',
      'hero.lead': 'Stockpot 是一本本地优先的私人账本：不登录也能记，账本安静地躺在你自己的 SQLite 里；需要同步时，再交给自己的服务器。',
      'hero.ctaPrimary': '下载 Android 版',
      'hero.ctaSecondary': '先看看界面',
      'hero.meta1': '单元测试全绿',
      'hero.meta2': '本地优先',
      'hero.meta3': '条更新通道',
      'hero.floatA.label': '净资产',
      'hero.floatB.title': '午餐 · 人情',

      'strip.1': '本地优先 SQLite',
      'strip.2': '自托管云同步',
      'strip.3': '3D 滚筒余额',
      'strip.4': '退款配对',
      'strip.5': '账单导入',
      'strip.6': '会翻账本的 AI',
      'strip.7': 'Porcelain Deck 双色板',
      'strip.8': '自建更新通道',

      'features.kicker': '功能',
      'features.title': '不止是记账，是把账管明白',
      'features.lead': '从一笔 38.50 的午饭，到一张信用卡的下月待还，再到满屋子物品的每天成本——都在同一套克制、安静的界面里。',

      'bento.a.tag': '记一笔',
      'bento.a.title': '一张表单，把一笔账说清楚',
      'bento.a.body': '支出、收入、转账共用一页：大号金额、五列分类格、快捷账户与时间，外加自带数字键盘。分类没有图标时退回名字首字，退款金额实时校验。',

      'bento.b.tag': '3D 滚筒余额',
      'bento.b.title': '余额滚动落位',
      'bento.b.body': '每位数字是一颗十面滚筒，按最短路径翻转、带级联延迟与轻微回弹。点一下，看它重新滚一遍。',
      'bento.b.btn': '再滚一次',

      'bento.c.tag': '本地优先',
      'bento.c.title': '账本，先属于你的手机',
      'bento.c.db': '本机 SQLite',
      'bento.c.link': '可选同步',
      'bento.c.server': '你的服务器',
      'bento.c.body': '所有账目先落在应用私有的 SQLite 里；不登录也能记账、搜索、导入与统计。想同步时，再连上自己（或默认）的服务器。',
      'bento.c.t1': '离线可用',
      'bento.c.t2': 'ledger.json 导出',
      'bento.c.t3': '与桌面端互通',

      'bento.d.tag': 'AI 助手',
      'bento.d.title': '会翻账本的对话',
      'bento.d.q': '这个月外卖花了多少？',
      'bento.d.a': '¥ 486.00，比上月少 23%。',
      'bento.d.body': '接任意 OpenAI 兼容接口，工具调用直接翻账本、算净资产、看持仓；密钥只存本机。',

      'bento.e.title': '安静的瓷面设计',
      'bento.e.body': '暖瓷画布、发丝线瓷卡、墨黑胶囊，和唯一一点陶土色焦点。深浅两套色板，由同一套 Token 驱动。',

      'more.title': '还有这些',
      'pill.1': '流水筛选与搜索',
      'pill.2': '日历视图',
      'pill.3': '账户分组',
      'pill.4': '信用卡待还',
      'pill.5': '物品栏',
      'pill.6': '项目收支',
      'pill.7': '股票与基金',
      'pill.8': '汇率行情',
      'pill.9': '桌面小组件',
      'pill.10': 'JSON 导入导出',
      'pill.11': '双通道自更新',

      'design.kicker': '设计',
      'design.title': '两套色板，一种安静',
      'design.lead': 'Porcelain Deck 来自一张暖瓷桌面的想象：白色发丝线瓷卡浮在画布上，墨黑只负责文字和主按钮，陶土色只标记焦点。深色不是反相，而是夜里同一张桌子。',
      'design.light': '浅色 · Light',
      'design.dark': '深色 · Dark',
      'design.token.title': '语义色 Token',
      'design.token.body': 'canvas / surface / well / ink / accent 与三组粉彩 chip，一色一职；换个主题只换取值，界面里不再散落魔法值。',
      'design.type.title': '无衬线排版，Barlow 数字',
      'design.type.body': '标题正文统一系统无衬线，层级只靠字号与字重；所有金额走 Barlow 窄体，等宽对齐不跳动。',
      'design.pill.title': '两种胶囊，一颗焦点',
      'design.pill.body': '主按钮是 52dp 墨黑实心胶囊，次按钮是白底描边胶囊；一颗陶土色圆点，是全屏唯一的暖色。',
      'design.pill.solid': '记一笔',
      'design.pill.ghost': '取消',

      'gallery.kicker': '界面',
      'gallery.title': '把克制，做进每一页',
      'gallery.lead': '浅色像一张摊开的暖瓷桌面，深色是夜里的一盏台灯。右上角切换深浅色，点开任意一张看大图。',

      'shot.overview.t': '总览',
      'shot.overview.s': '本月支出、每日柱图、分类环形与日历',
      'shot.entries.t': '流水',
      'shot.entries.s': '按日分组的账目卡片，无方框图标',
      'shot.editor.t': '记一笔',
      'shot.editor.s': '大号金额、分类格与自带键盘',
      'shot.assets.t': '资产',
      'shot.assets.s': '3D 滚筒净资产与资产构成色带',
      'shot.appearance.t': '外观与色板',
      'shot.appearance.s': '色板、字样与记账约定实时预览',
      'shot.items.t': '物品栏',
      'shot.items.s': '拍照登记物品，看每天摊下来多少钱',
      'shot.accounts.t': '账户',
      'shot.accounts.s': '按类型分组，信用卡显示下月待还',
      'shot.settings.t': '设置',
      'shot.settings.s': '外观、同步、更新通道与 AI 配置',
      'shot.calendar.t': '日历',
      'shot.calendar.s': '格子按当日花销着色，点开看当天流水',

      'download.kicker': '下载',
      'download.title': '把它放进你的口袋',
      'download.lead': 'APK 直接下发，不走应用商店。正式版求稳，尝鲜版先看到新界面。',
      'download.stable.tag': '正式版',
      'download.stable.desc': '稳定优先，适合每天记账。',
      'download.stable.btn': '下载正式版',
      'download.beta.tag': '尝鲜版',
      'download.beta.desc': '新界面与新功能先到这里，更新更勤。',
      'download.beta.btn': '下载尝鲜版',
      'download.meta.updated': '版本信息实时取自更新接口',
      'download.links.repo': 'GitHub 仓库',
      'download.links.releases': '全部版本',
      'download.links.design': '设计规范',

      'footer.tagline': '把每一笔，记得明明白白。',
      'footer.made': 'Jetpack Compose · Porcelain Deck · 本地优先',
      'footer.top': '回到顶部 ↑',

      'lightbox.close': '关闭',
    },

    en: {
      'meta.title': 'Stockpot — Every entry, kept in its place',
      'meta.desc': 'Stockpot is a local-first personal ledger. Record offline, keep the database in your own pocket, and sync to a server you control only when you want to.',
      'a11y.theme': 'Toggle dark mode',

      'nav.features': 'Features',
      'nav.design': 'Design',
      'nav.gallery': 'Interface',
      'nav.download': 'Download',
      'nav.cta': 'Get app',

      'hero.eyebrow': 'Stockpot · Personal ledger & assets',
      'hero.line1': 'Every entry,',
      'hero.line2': 'kept in its place',
      'hero.dot': '.',
      'hero.lead': 'Stockpot is a local-first personal ledger. Record offline, keep the database in your own pocket, and sync to a server you control only when you want to.',
      'hero.ctaPrimary': 'Download for Android',
      'hero.ctaSecondary': 'See the interface',
      'hero.meta1': 'unit tests passing',
      'hero.meta2': 'local-first',
      'hero.meta3': 'update channels',
      'hero.floatA.label': 'Net worth',
      'hero.floatB.title': 'Lunch · Friends',

      'strip.1': 'Local-first SQLite',
      'strip.2': 'Self-hosted sync',
      'strip.3': '3D drum balance',
      'strip.4': 'Refund pairing',
      'strip.5': 'Bill import',
      'strip.6': 'AI that reads your ledger',
      'strip.7': 'Porcelain Deck palettes',
      'strip.8': 'Own update channels',

      'features.kicker': 'Features',
      'features.title': 'More than bookkeeping',
      'features.lead': 'From a ¥38.50 lunch to next month’s card bill to the daily cost of everything you own — all inside one calm, restrained interface.',

      'bento.a.tag': 'Quick entry',
      'bento.a.title': 'One form, one clear entry',
      'bento.a.body': 'Expense, income and transfer share a single page: a big amount, a five-column category grid, quick account and time chips, and a built-in keypad. Categories without an icon fall back to their first character, and refunds are checked as you type.',

      'bento.b.tag': '3D drum balance',
      'bento.b.title': 'Balances roll into place',
      'bento.b.body': 'Every digit is a ten-faced drum that rolls along the shortest path with staggered timing and a gentle spring. Tap to roll it again.',
      'bento.b.btn': 'Roll again',

      'bento.c.tag': 'Local-first',
      'bento.c.title': 'Your ledger stays on your phone',
      'bento.c.db': 'On-device SQLite',
      'bento.c.link': 'optional sync',
      'bento.c.server': 'Your server',
      'bento.c.body': 'Every entry lands in a private SQLite database first. Record, search, import and report without signing in — sync only when you choose to.',
      'bento.c.t1': 'Works offline',
      'bento.c.t2': 'ledger.json export',
      'bento.c.t3': 'Syncs with desktop',

      'bento.d.tag': 'AI assistant',
      'bento.d.title': 'A chat that reads the ledger',
      'bento.d.q': 'How much on takeout this month?',
      'bento.d.a': '¥486.00 — 23% less than last month.',
      'bento.d.body': 'Plug in any OpenAI-compatible endpoint and let tool calls query entries, net worth and holdings. Keys never leave the device.',

      'bento.e.title': 'A quiet porcelain surface',
      'bento.e.body': 'Warm porcelain canvas, hairline cards, ink pills and a single terracotta accent. Two palettes, one token file.',

      'more.title': 'Also inside',
      'pill.1': 'Filters & search',
      'pill.2': 'Calendar view',
      'pill.3': 'Account groups',
      'pill.4': 'Card due dates',
      'pill.5': 'Item tracker',
      'pill.6': 'Project budgets',
      'pill.7': 'Stocks & funds',
      'pill.8': 'FX rates',
      'pill.9': 'Home widgets',
      'pill.10': 'JSON import & export',
      'pill.11': 'Dual update channels',

      'design.kicker': 'Design',
      'design.title': 'Two palettes, one calm',
      'design.lead': 'Porcelain Deck starts from a warm porcelain desk: white hairline cards rest on the canvas, ink is reserved for type and primary actions, terracotta marks the single point of focus. Dark mode isn’t an inversion — it’s the same desk at night.',
      'design.light': 'Light',
      'design.dark': 'Dark',
      'design.token.title': 'Semantic colour tokens',
      'design.token.body': 'canvas / surface / well / ink / accent plus three pastel chips — one role per colour. A theme only swaps values; no stray magic numbers in the UI.',
      'design.type.title': 'Sans typography, Barlow figures',
      'design.type.body': 'Headlines and body share the system sans; hierarchy comes from size and weight alone. Every amount is set in Barlow tabular figures so numbers never jump.',
      'design.pill.title': 'Two pills, one point of focus',
      'design.pill.body': 'The primary button is a 52dp ink pill; the secondary is a surface pill with a hairline. A single terracotta dot is the only warm colour on screen.',
      'design.pill.solid': 'Add entry',
      'design.pill.ghost': 'Cancel',

      'gallery.kicker': 'Interface',
      'gallery.title': 'Restraint, page by page',
      'gallery.lead': 'Light feels like a porcelain desk in the morning; dark is a lamp at night. Toggle the theme in the header, or tap any shot to enlarge it.',

      'shot.overview.t': 'Overview',
      'shot.overview.s': 'Monthly spend, daily bars, category ring and calendar',
      'shot.entries.t': 'Entries',
      'shot.entries.s': 'Day-grouped ledger cards, no boxed icons',
      'shot.editor.t': 'Entry editor',
      'shot.editor.s': 'Big amount, category grid and built-in keypad',
      'shot.assets.t': 'Assets',
      'shot.assets.s': '3D drum net worth and allocation band',
      'shot.appearance.t': 'Appearance',
      'shot.appearance.s': 'Live preview of palette, type and ledger conventions',
      'shot.items.t': 'Items',
      'shot.items.s': 'Photograph belongings and see their daily cost',
      'shot.accounts.t': 'Accounts',
      'shot.accounts.s': 'Grouped by type; cards show next month’s due',
      'shot.settings.t': 'Settings',
      'shot.settings.s': 'Appearance, sync, update channels and AI setup',
      'shot.calendar.t': 'Calendar',
      'shot.calendar.s': 'Cells tinted by daily spend; tap to see that day',

      'download.kicker': 'Download',
      'download.title': 'Put it in your pocket',
      'download.lead': 'APKs ship straight from our own server. Stable for calm days, Beta for the newest interface.',
      'download.stable.tag': 'Stable',
      'download.stable.desc': 'Stability first, for everyday bookkeeping.',
      'download.stable.btn': 'Download stable',
      'download.beta.tag': 'Beta',
      'download.beta.desc': 'New interfaces and features arrive here first, updated more often.',
      'download.beta.btn': 'Download beta',
      'download.meta.updated': 'Version info is fetched live from the update API',
      'download.links.repo': 'GitHub repo',
      'download.links.releases': 'All releases',
      'download.links.design': 'Design spec',

      'footer.tagline': 'Every entry, kept in its place.',
      'footer.made': 'Jetpack Compose · Porcelain Deck · Local-first',
      'footer.top': 'Back to top ↑',

      'lightbox.close': 'Close',
    },
  };

  const langBtn = document.getElementById('langToggle');
  const themeBtn = document.getElementById('themeToggle');
  const browserLang = (navigator.language || 'zh').toLowerCase();
  const query = new URLSearchParams(window.location.search);
  const queryLang = query.get('lang');
  const initialLang = queryLang === 'en' || queryLang === 'zh' ? queryLang : null;
  let lang = initialLang || store.get('sp-lang') || (browserLang.startsWith('zh') ? 'zh' : 'en');

  function applyLang() {
    const dict = I18N[lang] || I18N.zh;
    document.querySelectorAll('[data-i18n]').forEach((el) => {
      const key = el.dataset.i18n;
      if (dict[key] != null) el.textContent = dict[key];
    });
    document.querySelectorAll('[data-i18n-a]').forEach((el) => {
      const key = el.dataset.i18nA;
      if (dict[key] != null) el.setAttribute('aria-label', dict[key]);
    });
    root.lang = lang === 'zh' ? 'zh-CN' : 'en';
    document.title = dict['meta.title'];
    const desc = document.querySelector('meta[name="description"]');
    if (desc) desc.setAttribute('content', dict['meta.desc']);
    if (langBtn) {
      langBtn.textContent = lang === 'zh' ? 'EN' : '中文';
      langBtn.setAttribute('aria-label', lang === 'zh' ? 'Switch to English' : '切换到中文');
    }
    const lbClose = document.getElementById('lbClose');
    if (lbClose) lbClose.setAttribute('aria-label', dict['lightbox.close'] || 'Close');
  }

  if (langBtn) {
    langBtn.addEventListener('click', () => {
      lang = lang === 'zh' ? 'en' : 'zh';
      store.set('sp-lang', lang);
      applyLang();
    });
  }

  /* ------------------------------ Theme ------------------------------ */

  const themeMeta = document.querySelector('meta[name="theme-color"]');
  const pairedImages = document.querySelectorAll('img[data-light][data-dark]');

  function applyTheme(theme) {
    root.dataset.theme = theme;
    pairedImages.forEach((img) => {
      const next = theme === 'dark' ? img.dataset.dark : img.dataset.light;
      if (next && img.getAttribute('src') !== next) img.setAttribute('src', next);
    });
    if (themeMeta) themeMeta.setAttribute('content', theme === 'dark' ? '#161513' : '#F7F5F0');
    if (themeBtn) themeBtn.setAttribute('aria-pressed', theme === 'dark' ? 'true' : 'false');
  }

  let theme = root.dataset.theme === 'dark' ? 'dark' : 'light';
  applyTheme(theme);

  if (themeBtn) {
    themeBtn.addEventListener('click', () => {
      theme = theme === 'dark' ? 'light' : 'dark';
      store.set('sp-theme', theme);
      applyTheme(theme);
    });
  }

  /* ------------------------------ Header scroll state ------------------------------ */

  const header = document.querySelector('.site-header');
  const onScroll = () => {
    if (header) header.classList.toggle('scrolled', window.scrollY > 8);
  };
  window.addEventListener('scroll', onScroll, { passive: true });
  onScroll();

  /* ------------------------------ Reveal on scroll ------------------------------ */

  const reveals = document.querySelectorAll('.reveal');
  if ('IntersectionObserver' in window) {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        if (entry.isIntersecting) {
          entry.target.classList.add('in');
          io.unobserve(entry.target);
        }
      });
    }, { threshold: 0.1, rootMargin: '0px 0px -36px 0px' });
    reveals.forEach((el) => io.observe(el));
  } else {
    reveals.forEach((el) => el.classList.add('in'));
  }

  /* ------------------------------ Hero parallax ------------------------------ */

  const stage = document.getElementById('heroStage');
  const reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const finePointer = window.matchMedia && window.matchMedia('(pointer: fine)').matches;

  if (stage && finePointer && !reduceMotion) {
    let raf = 0;
    let tx = 0;
    let ty = 0;
    stage.addEventListener('pointermove', (event) => {
      const rect = stage.getBoundingClientRect();
      tx = ((event.clientX - rect.left) / rect.width - 0.5) * 2;
      ty = ((event.clientY - rect.top) / rect.height - 0.5) * 2;
      if (!raf) {
        raf = requestAnimationFrame(() => {
          raf = 0;
          stage.style.setProperty('--px', tx.toFixed(3));
          stage.style.setProperty('--py', ty.toFixed(3));
        });
      }
    });
    stage.addEventListener('pointerleave', () => {
      stage.style.setProperty('--px', '0');
      stage.style.setProperty('--py', '0');
    });
  }

  /* ------------------------------ 3D drum balance demo ------------------------------ */

  const drumDigits = document.getElementById('drumDigits');
  const drumBtn = document.getElementById('drumBtn');
  const DRUM_START = '12,480.36';
  const CELL_EM = 1.15;
  const drumCols = [];

  function buildDrum(str) {
    if (!drumDigits) return;
    drumDigits.innerHTML = '';
    drumCols.length = 0;
    Array.from(str).forEach((ch) => {
      if (/\d/.test(ch)) {
        const col = document.createElement('span');
        col.className = 'digit-col';
        const strip = document.createElement('span');
        strip.className = 'digit-strip';
        for (let copy = 0; copy < 2; copy += 1) {
          for (let d = 0; d < 10; d += 1) {
            const cell = document.createElement('span');
            cell.className = 'digit-cell';
            cell.textContent = String(d);
            strip.appendChild(cell);
          }
        }
        const pos = parseInt(ch, 10);
        strip.style.transition = 'none';
        strip.style.transform = `translateY(${-pos * CELL_EM}em)`;
        col.appendChild(strip);
        drumDigits.appendChild(col);
        drumCols.push({ strip, pos, timer: 0 });
        requestAnimationFrame(() => { strip.style.transition = ''; });
      } else {
        const sep = document.createElement('span');
        sep.className = 'drum-sep';
        sep.textContent = ch;
        drumDigits.appendChild(sep);
      }
    });
  }

  function fmtAmount(value) {
    return value.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  }

  function rollDrum() {
    if (!drumCols.length) return;
    // Keep five whole digits so the column structure never changes mid-roll.
    const target = fmtAmount(Math.random() * 89999.99 + 10000);
    const digits = target.replace(/\D/g, '');
    drumCols.forEach((col, i) => {
      const nextDigit = parseInt(digits[i] || '0', 10);
      let delta = (nextDigit - (col.pos % 10) + 10) % 10;
      if (delta === 0) delta = 10;
      if (reduceMotion) {
        col.strip.style.transition = 'none';
        col.pos = nextDigit;
        col.strip.style.transform = `translateY(${-col.pos * CELL_EM}em)`;
        return;
      }
      const nextPos = col.pos + delta;
      window.clearTimeout(col.timer);
      col.strip.style.transitionDelay = `${i * 45}ms`;
      col.strip.style.transform = `translateY(${-nextPos * CELL_EM}em)`;
      col.timer = window.setTimeout(() => {
        // Snap back to the equivalent 0–9 position; the strip repeats, so nothing moves.
        col.strip.style.transition = 'none';
        col.pos = nextPos % 10;
        col.strip.style.transform = `translateY(${-col.pos * CELL_EM}em)`;
        col.strip.style.transitionDelay = '0ms';
        void col.strip.offsetHeight;
        col.strip.style.transition = '';
      }, 820 + i * 45 + 140);
    });
  }

  buildDrum(DRUM_START);
  if (drumBtn) drumBtn.addEventListener('click', rollDrum);

  const drumCard = document.querySelector('.bento-b');
  if (drumCard && 'IntersectionObserver' in window && !reduceMotion) {
    let rolled = false;
    const drumObserver = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        if (entry.isIntersecting && !rolled) {
          rolled = true;
          window.setTimeout(rollDrum, 520);
          drumObserver.disconnect();
        }
      });
    }, { threshold: 0.45 });
    drumObserver.observe(drumCard);
  }

  /* ------------------------------ Gallery lightbox ------------------------------ */

  const lightbox = document.getElementById('lightbox');
  const lbImg = document.getElementById('lbImg');
  const lbCap = document.getElementById('lbCap');
  const lbClose = document.getElementById('lbClose');

  function openLightbox(shot) {
    if (!lightbox || !lbImg) return;
    const img = shot.querySelector('img');
    if (!img) return;
    lbImg.src = img.getAttribute('src') || '';
    lbImg.alt = img.getAttribute('alt') || '';
    if (lbCap) {
      const parts = Array.from(shot.querySelectorAll('figcaption b, figcaption span'))
        .map((el) => el.textContent.trim())
        .filter(Boolean);
      lbCap.textContent = parts.join(' · ');
    }
    lightbox.hidden = false;
    document.body.classList.add('no-scroll');
  }

  function closeLightbox() {
    if (!lightbox) return;
    lightbox.hidden = true;
    document.body.classList.remove('no-scroll');
  }

  document.querySelectorAll('.shot').forEach((shot) => {
    shot.addEventListener('click', () => openLightbox(shot));
    shot.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' || event.key === ' ') {
        event.preventDefault();
        openLightbox(shot);
      }
    });
  });

  if (lbClose) lbClose.addEventListener('click', closeLightbox);
  if (lightbox) {
    lightbox.addEventListener('click', (event) => {
      if (event.target === lightbox) closeLightbox();
    });
  }
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') closeLightbox();
  });

  /* ------------------------------ Live release info ------------------------------ */

  const API_BASE = 'https://api.stockpot.neeto.cn/api/v1/app/latest?platform=android&versionCode=0';

  function fmtSize(bytes) {
    if (!bytes) return '';
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  }

  async function hydrateRelease(channel, verEl, metaEl, btnEl) {
    if (!verEl || !metaEl || !btnEl) return;
    try {
      const url = channel ? `${API_BASE}&channel=${channel}` : API_BASE;
      const res = await fetch(url, { headers: { Accept: 'application/json' } });
      if (!res.ok) return;
      const data = await res.json();
      const latest = data && data.latest;
      if (!latest) return;
      verEl.textContent = latest.versionName;
      metaEl.textContent = `versionCode ${latest.versionCode} · ${fmtSize(latest.size)} · Android 8.0+`;
      if (latest.downloadUrl) btnEl.setAttribute('href', latest.downloadUrl);
    } catch (e) {
      // Keep the static fallback values already in the markup.
    }
  }

  hydrateRelease('', document.getElementById('verStable'), document.getElementById('metaStable'), document.getElementById('dlStable'));
  hydrateRelease('beta', document.getElementById('verBeta'), document.getElementById('metaBeta'), document.getElementById('dlBeta'));

  applyLang();
})();
