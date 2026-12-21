(function () {
  'use strict';

  var TOKEN_KEY = 'shortlist-token';
  var ROLE_KEY = 'shortlist-role';
  var THEME_KEY = 'shortlist-theme';

  var state = {
    token: localStorage.getItem(TOKEN_KEY) || null,
    role: localStorage.getItem(ROLE_KEY) || null,
    demoMode: false,
    authMode: 'login',
    jobs: [],
    resumes: [],
    selectedJobId: null,
    rankingsByJob: {},
    pollTimer: null
  };

  /* ---------- Safe DOM helpers (no raw HTML injection) ---------- */
  function el(tag, className, children) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (children !== undefined && children !== null) {
      appendChildren(node, children);
    }
    return node;
  }

  function appendChildren(parent, children) {
    if (Array.isArray(children)) {
      children.forEach(function (c) {
        if (c !== null && c !== undefined) appendChildren(parent, c);
      });
    } else if (typeof children === 'string' || typeof children === 'number') {
      parent.appendChild(document.createTextNode(String(children)));
    } else if (children instanceof Node) {
      parent.appendChild(children);
    }
  }

  function clear(node) {
    while (node.firstChild) node.removeChild(node.firstChild);
  }

  function icon(name, extraClass) {
    var span = el('span', 'material-symbols-outlined ' + (extraClass || 'text-[18px]'), name);
    span.setAttribute('aria-hidden', 'true');
    return span;
  }

  /* ---------- Theme Toggle (synced with <meta name="color-scheme">) ---------- */
  function syncThemeUI() {
    var stored = localStorage.getItem(THEME_KEY);
    var systemDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
    var isDark = stored === 'dark' || (stored !== 'light' && systemDark);
    var meta = document.querySelector('meta[name="color-scheme"]');
    if (meta) {
      meta.content = stored === 'dark' || stored === 'light' ? stored : 'light dark';
    }
    document.documentElement.classList.toggle('dark', isDark);

    document.querySelectorAll('[data-theme-icon]').forEach(function (node) {
      node.textContent = isDark ? 'light_mode' : 'dark_mode';
    });
    document.querySelectorAll('[data-theme-label]').forEach(function (node) {
      node.textContent = isDark ? 'Light mode' : 'Dark mode';
    });
  }

  function toggleTheme() {
    var isCurrentlyDark = document.documentElement.classList.contains('dark');
    var target = isCurrentlyDark ? 'light' : 'dark';
    var systemDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
    var systemScheme = systemDark ? 'dark' : 'light';
    if (target === systemScheme) {
      localStorage.removeItem(THEME_KEY);
    } else {
      localStorage.setItem(THEME_KEY, target);
    }
    syncThemeUI();
  }

  window.addEventListener('storage', function (e) {
    if (e.key === THEME_KEY) syncThemeUI();
  });

  /* ---------- Dialog Light-Dismiss Fallback for Safari ---------- */
  function installDialogLightDismissFallback() {
    if ('closedBy' in HTMLDialogElement.prototype) return;
    document.querySelectorAll('dialog[closedby="any"]').forEach(function (dialog) {
      var pressedOutside = false;
      var outside = function (e) {
        var r = dialog.getBoundingClientRect();
        return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
      };
      dialog.addEventListener('pointerdown', function (e) { pressedOutside = outside(e); });
      dialog.addEventListener('pointerup', function (e) {
        if (pressedOutside && outside(e)) dialog.close();
      });
    });
  }

  /* ---------- API Client (with standalone Demo Preview support) ---------- */
  function seedDemoData() {
    state.jobs = [
      {
        id: 1,
        title: 'Java Backend Intern',
        description: 'Build REST services and database migrations for our core candidate scoring API.',
        minExperienceYears: 2,
        minEducationLevel: 2,
        requiredSkills: ['Java', 'Spring Boot', 'SQL'],
        preferredSkills: ['Docker', 'Kafka']
      },
      {
        id: 2,
        title: 'Full-Stack Engineer',
        description: 'Own end-to-end recruiter workflows across React views and Node.js parsing pipelines.',
        minExperienceYears: 3,
        minEducationLevel: 2,
        requiredSkills: ['TypeScript', 'React', 'PostgreSQL'],
        preferredSkills: ['GraphQL', 'Redis']
      },
      {
        id: 3,
        title: 'Data Analyst',
        description: 'Analyze hiring funnel conversion, score calibration, and skill-gap trends across cohorts.',
        minExperienceYears: 2,
        minEducationLevel: 2,
        requiredSkills: ['SQL', 'Python', 'dbt'],
        preferredSkills: ['Looker', 'BigQuery']
      },
      {
        id: 4,
        title: 'DevOps Engineer',
        description: 'Scale containerized resume workers, observability dashboards, and zero-downtime releases.',
        minExperienceYears: 4,
        minEducationLevel: 2,
        requiredSkills: ['Kubernetes', 'Terraform', 'AWS'],
        preferredSkills: ['Prometheus', 'Go']
      },
      {
        id: 5,
        title: 'QA Automation Engineer',
        description: 'Maintain end-to-end test suites for PDF extraction accuracy and scoring determinism.',
        minExperienceYears: 2,
        minEducationLevel: 2,
        requiredSkills: ['Playwright', 'TypeScript', 'CI/CD'],
        preferredSkills: ['PyTest', 'k6']
      },
      {
        id: 6,
        title: 'Product Designer',
        description: 'Shape data-dense analytical workflows, score visualizations, and recruiter review tools.',
        minExperienceYears: 3,
        minEducationLevel: 0,
        requiredSkills: ['Figma', 'Design systems', 'Prototyping'],
        preferredSkills: ['HTML5', 'User research']
      }
    ];
    state.resumes = [
      {
        id: 101,
        originalFilename: 'aarav_sharma_cv.pdf',
        status: 'PARSED',
        candidateName: 'Aarav Sharma',
        years: 4.0,
        skills: ['Java', 'Spring Boot', 'SQL', 'Docker', 'Kafka', 'PostgreSQL'],
        failureReason: null
      },
      {
        id: 102,
        originalFilename: 'priya_nair_backend.pdf',
        status: 'PARSED',
        candidateName: 'Priya Nair',
        years: 3.0,
        skills: ['Java', 'Spring Boot', 'TypeScript', 'React', 'PostgreSQL', 'Redis'],
        failureReason: null
      },
      {
        id: 103,
        originalFilename: 'vikram_mehta_data.docx',
        status: 'PARSED',
        candidateName: 'Vikram Mehta',
        years: 2.5,
        skills: ['Python', 'SQL', 'dbt', 'BigQuery', 'Docker'],
        failureReason: null
      },
      {
        id: 104,
        originalFilename: 'scanned_resume.pdf',
        status: 'FAILED',
        candidateName: 'Scanned Resume',
        years: null,
        skills: [],
        failureReason: 'No extractable text found in document (it may be a scanned image or empty file)'
      }
    ];
    state.rankingsByJob = {};
    state.jobs.forEach(function (job) {
      state.rankingsByJob[job.id] = computeDemoRankings(job);
    });
    state.selectedJobId = 1;
  }

  function computeDemoRankings(job) {
    var parsed = state.resumes.filter(function (r) { return r.status === 'PARSED'; });
    return parsed.map(function (r) {
      var candSkills = (r.skills || []).map(function (s) { return s.toLowerCase(); });
      var req = job.requiredSkills || [];
      var pref = job.preferredSkills || [];
      var reqMatched = req.filter(function (s) { return candSkills.indexOf(s.toLowerCase()) >= 0; });
      var reqMissing = req.filter(function (s) { return candSkills.indexOf(s.toLowerCase()) < 0; });
      var prefMatched = pref.filter(function (s) { return candSkills.indexOf(s.toLowerCase()) >= 0; });
      var prefMissing = pref.filter(function (s) { return candSkills.indexOf(s.toLowerCase()) < 0; });

      var reqScore = req.length === 0 ? 45.0 : Math.round((45 * reqMatched.length / req.length) * 10) / 10;
      var prefScore = pref.length === 0 ? 15.0 : Math.round((15 * prefMatched.length / pref.length) * 10) / 10;
      var reqExp = Number(job.minExperienceYears || 0);
      var candExp = r.years !== null ? Number(r.years) : 0;
      var expScore = reqExp <= 0 ? 20.0 : Math.round((20 * Math.min(1, candExp / reqExp)) * 10) / 10;
      var eduScore = 10.0;
      var simScore = Math.round((3.0 + (reqMatched.length * 1.5)) * 10) / 10;
      if (simScore > 10.0) simScore = 10.0;
      var totalScore = Math.round((reqScore + prefScore + expScore + eduScore + simScore) * 10) / 10;

      return {
        resumeId: r.id,
        candidateName: r.candidateName,
        totalScore: totalScore,
        breakdown: {
          requiredSkills: { score: reqScore, matched: reqMatched, missing: reqMissing },
          preferredSkills: { score: prefScore, matched: prefMatched, missing: prefMissing },
          experience: { score: expScore, candidateYears: r.years, required: job.minExperienceYears },
          education: { score: eduScore },
          textSimilarity: { score: simScore }
        }
      };
    }).sort(function (a, b) { return b.totalScore - a.totalScore || a.resumeId - b.resumeId; });
  }

  function startDemoMode() {
    state.demoMode = true;
    state.token = 'demo-preview-token';
    state.role = 'RECRUITER';
    seedDemoData();
    if (!window.location.hash || window.location.hash === '#sign-out') {
      window.location.hash = '#jobs';
    }
    renderApp();
    showToast('Frontend Demo Mode active — showing interactive sample data (no backend required).', false);
  }

  function handleDemoApi(path, opts) {
    var method = (opts.method || 'GET').toUpperCase();
    if (path === '/api/jobs' && method === 'GET') {
      return Promise.resolve(state.jobs.slice());
    }
    if (path === '/api/jobs' && method === 'POST') {
      var body = JSON.parse(opts.body);
      var created = Object.assign({ id: Date.now() }, body);
      state.jobs.unshift(created);
      return Promise.resolve(created);
    }
    if (path.indexOf('/api/jobs/') === 0 && method === 'DELETE') {
      var delJobId = Number(path.split('/')[3]);
      state.jobs = state.jobs.filter(function (j) { return j.id !== delJobId; });
      delete state.rankingsByJob[delJobId];
      return Promise.resolve(null);
    }
    if (path.match(/^\/api\/jobs\/\d+\/match$/) && method === 'POST') {
      var mJobId = Number(path.split('/')[3]);
      var targetJob = state.jobs.find(function (j) { return j.id === mJobId; });
      var ranks = targetJob ? computeDemoRankings(targetJob) : [];
      state.rankingsByJob[mJobId] = ranks;
      return Promise.resolve({ processed: ranks.length });
    }
    if (path.match(/^\/api\/jobs\/\d+\/rankings$/) && method === 'GET') {
      var rJobId = Number(path.split('/')[3]);
      return Promise.resolve(state.rankingsByJob[rJobId] || []);
    }
    if (path === '/api/resumes' && method === 'GET') {
      return Promise.resolve(state.resumes.slice());
    }
    if (path === '/api/resumes' && method === 'POST') {
      var file = opts.body && opts.body.get ? opts.body.get('file') : null;
      var filename = file ? file.name : 'uploaded_resume.pdf';
      var baseName = filename.replace(/\.[^.]+$/, '').replace(/[_-]+/g, ' ');
      var newId = Date.now();
      state.resumes.unshift({
        id: newId,
        originalFilename: filename,
        status: 'PENDING',
        candidateName: baseName,
        years: null,
        skills: [],
        failureReason: null
      });
      setTimeout(function () {
        var found = state.resumes.find(function (r) { return r.id === newId; });
        if (found) {
          found.status = 'PARSED';
          found.years = 3.0;
          found.skills = ['Java', 'Spring Boot', 'Docker', 'PostgreSQL'];
          if (parseRoute() === 'resumes' || parseRoute() === 'overview') {
            renderRoute(parseRoute());
          }
        }
      }, 1200);
      return Promise.resolve({ id: newId, status: 'PENDING' });
    }
    if (path.match(/^\/api\/resumes\/\d+$/) && method === 'DELETE') {
      var delResId = Number(path.split('/')[3]);
      state.resumes = state.resumes.filter(function (r) { return r.id !== delResId; });
      Object.keys(state.rankingsByJob).forEach(function (jId) {
        state.rankingsByJob[jId] = (state.rankingsByJob[jId] || []).filter(function (rk) { return rk.resumeId !== delResId; });
      });
      return Promise.resolve(null);
    }
    return Promise.resolve(null);
  }

  function apiFetch(path, options) {
    var opts = options || {};
    if (state.demoMode) {
      return handleDemoApi(path, opts);
    }
    var headers = Object.assign({}, opts.headers || {});
    if (state.token) {
      headers['Authorization'] = 'Bearer ' + state.token;
    }
    if (!(opts.body instanceof FormData) && opts.body && !headers['Content-Type']) {
      headers['Content-Type'] = 'application/json';
    }
    return fetch(path, Object.assign({}, opts, { headers: headers })).then(function (res) {
      if (res.status === 401 && !path.startsWith('/api/auth/')) {
        signOut();
        throw new Error('Session expired. Please sign in again.');
      }
      if (res.status === 204) return null;
      return res.text().then(function (txt) {
        var data = null;
        try { data = txt ? JSON.parse(txt) : null; } catch (e) { data = null; }
        if (!res.ok) {
          var msg = (data && data.message) ? data.message : ('Request failed (' + res.status + ')');
          throw new Error(msg);
        }
        return data;
      });
    });
  }

  function showToast(message, isError) {
    var toast = document.getElementById('global-toast');
    if (!toast) return;
    clear(toast);
    toast.className = 'px-lg py-md rounded-md border text-body-md flex items-center justify-between gap-md ' +
      (isError
        ? 'bg-error-bg text-on-error-bg border-error/20'
        : 'bg-success-bg text-on-success-bg border-success/20');
    toast.appendChild(el('span', '', message));
    var closeBtn = el('button', 'text-current opacity-80 hover:opacity-100', icon('close', 'text-[18px]'));
    closeBtn.type = 'button';
    closeBtn.setAttribute('aria-label', 'Dismiss notice');
    closeBtn.addEventListener('click', function () { toast.classList.add('hidden'); });
    toast.appendChild(closeBtn);
    toast.classList.remove('hidden');
  }

  function hideToast() {
    var toast = document.getElementById('global-toast');
    if (toast) toast.classList.add('hidden');
  }

  /* ---------- Auth Flow ---------- */
  function setSession(token, role) {
    state.token = token;
    state.role = role;
    localStorage.setItem(TOKEN_KEY, token);
    localStorage.setItem(ROLE_KEY, role);
  }

  function signOut() {
    stopPolling();
    state.demoMode = false;
    state.token = null;
    state.role = null;
    state.jobs = [];
    state.resumes = [];
    state.rankingsByJob = {};
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(ROLE_KEY);
    renderApp();
  }

  function switchAuthMode(mode) {
    state.authMode = mode;
    var isRegister = mode === 'register';
    var tabLogin = document.getElementById('tab-login');
    var tabRegister = document.getElementById('tab-register');
    var roleGroup = document.getElementById('auth-role-group');
    var passwordInput = document.getElementById('auth-password');
    var submitBtn = document.getElementById('auth-submit');
    var errBox = document.getElementById('auth-error');

    errBox.classList.add('hidden');
    tabLogin.setAttribute('aria-selected', String(!isRegister));
    tabRegister.setAttribute('aria-selected', String(isRegister));

    var activeClasses = 'flex-1 py-sm px-md rounded-sm font-label text-label-md bg-light-surface dark:bg-dark-surface text-light-on-surface dark:text-dark-on-surface shadow-sm transition-colors';
    var inactiveClasses = 'flex-1 py-sm px-md rounded-sm font-label text-label-md text-light-on-surface-muted dark:text-dark-on-surface-muted transition-colors';
    tabLogin.className = isRegister ? inactiveClasses : activeClasses;
    tabRegister.className = isRegister ? activeClasses : inactiveClasses;

    roleGroup.classList.toggle('hidden', !isRegister);
    passwordInput.setAttribute('autocomplete', isRegister ? 'new-password' : 'current-password');
    submitBtn.textContent = isRegister ? 'Create account' : 'Sign in';
  }

  function handleAuthSubmit(e) {
    e.preventDefault();
    var email = document.getElementById('auth-email').value.trim();
    var password = document.getElementById('auth-password').value;
    var errBox = document.getElementById('auth-error');
    var submitBtn = document.getElementById('auth-submit');
    errBox.classList.add('hidden');

    if (!email || password.length < 6) {
      errBox.textContent = 'Enter a valid email and a password of at least 6 characters.';
      errBox.classList.remove('hidden');
      return;
    }

    submitBtn.disabled = true;
    var flow;
    if (state.authMode === 'register') {
      var role = document.querySelector('input[name="role"]:checked').value;
      flow = apiFetch('/api/auth/register', {
        method: 'POST',
        body: JSON.stringify({ email: email, password: password, role: role })
      }).then(function () {
        return apiFetch('/api/auth/login', {
          method: 'POST',
          body: JSON.stringify({ email: email, password: password })
        });
      });
    } else {
      flow = apiFetch('/api/auth/login', {
        method: 'POST',
        body: JSON.stringify({ email: email, password: password })
      });
    }

    flow.then(function (data) {
      setSession(data.token, data.role);
      if (!window.location.hash || window.location.hash === '#sign-out') {
        window.location.hash = '#jobs';
      }
      renderApp();
    }).catch(function (err) {
      errBox.textContent = err.message;
      errBox.classList.remove('hidden');
    }).finally(function () {
      submitBtn.disabled = false;
    });
  }

  /* ---------- Routing & Data Loading ---------- */
  function parseRoute() {
    var hash = (window.location.hash || '#jobs').replace(/^#/, '');
    var parts = hash.split('?');
    var route = parts[0] || 'jobs';
    if (['overview', 'jobs', 'resumes', 'rankings'].indexOf(route) === -1) {
      route = 'jobs';
    }
    var params = new URLSearchParams(parts[1] || '');
    var jobIdParam = params.get('jobId');
    if (jobIdParam) {
      state.selectedJobId = Number(jobIdParam);
    }
    return route;
  }

  function updateSidebarNav(route) {
    document.querySelectorAll('.nav-link').forEach(function (link) {
      var target = link.getAttribute('data-nav');
      var isActive = target === route;
      var iconNode = link.querySelector('.material-symbols-outlined');
      if (isActive) {
        link.setAttribute('aria-current', 'page');
        link.className = 'nav-link flex items-center gap-md px-md py-sm rounded-button bg-sidebar-surface text-on-sidebar font-label text-label-lg border border-dark-border shrink-0';
        if (iconNode) iconNode.classList.add('text-brand-periwinkle');
      } else {
        link.removeAttribute('aria-current');
        link.className = 'nav-link flex items-center gap-md px-md py-sm rounded-button text-on-sidebar-muted hover:text-on-sidebar hover:bg-sidebar-surface font-label text-label-lg transition-colors duration-state-change shrink-0';
        if (iconNode) iconNode.classList.remove('text-brand-periwinkle');
      }
    });

    var roleBadge = document.getElementById('user-role-badge');
    if (roleBadge) roleBadge.textContent = state.role || '';

    var titleMap = {
      overview: 'Overview — ShortList',
      jobs: 'Jobs — ShortList',
      resumes: 'Resumes — ShortList',
      rankings: 'Rankings — ShortList'
    };
    document.title = titleMap[route] || 'ShortList';
  }

  function loadDataAndRender() {
    var route = parseRoute();
    updateSidebarNav(route);

    Promise.all([
      apiFetch('/api/jobs'),
      apiFetch('/api/resumes')
    ]).then(function (results) {
      state.jobs = results[0] || [];
      state.resumes = results[1] || [];

      if (!state.selectedJobId && state.jobs.length > 0) {
        state.selectedJobId = state.jobs[0].id;
      }

      if (state.role === 'RECRUITER' && (route === 'jobs' || route === 'overview' || route === 'rankings')) {
        var rankingPromises = state.jobs.map(function (job) {
          return apiFetch('/api/jobs/' + job.id + '/rankings')
            .then(function (ranks) { state.rankingsByJob[job.id] = ranks || []; })
            .catch(function () { state.rankingsByJob[job.id] = []; });
        });
        return Promise.all(rankingPromises).then(function () {
          renderRoute(route);
        });
      }
      renderRoute(route);
    }).catch(function (err) {
      showToast(err.message, true);
    }).finally(function () {
      managePolling();
    });
  }

  function managePolling() {
    var hasPending = state.resumes.some(function (r) { return r.status === 'PENDING'; });
    if (hasPending && !state.pollTimer) {
      state.pollTimer = setInterval(function () {
        if (!state.token) {
          stopPolling();
          return;
        }
        apiFetch('/api/resumes').then(function (resumes) {
          state.resumes = resumes || [];
          var stillPending = state.resumes.some(function (r) { return r.status === 'PENDING'; });
          if (!stillPending) stopPolling();
          var route = parseRoute();
          if (route === 'resumes' || route === 'overview') {
            renderRoute(route);
          }
        }).catch(function () { stopPolling(); });
      }, 2000);
    } else if (!hasPending) {
      stopPolling();
    }
  }

  function stopPolling() {
    if (state.pollTimer) {
      clearInterval(state.pollTimer);
      state.pollTimer = null;
    }
  }

  /* ---------- Views ---------- */
  function renderApp() {
    var authView = document.getElementById('auth-view');
    var appShell = document.getElementById('app-shell');

    if (!state.token) {
      authView.classList.remove('hidden');
      appShell.classList.add('hidden');
      document.title = 'Sign in — ShortList';
      return;
    }

    authView.classList.add('hidden');
    appShell.classList.remove('hidden');
    loadDataAndRender();
  }

  function renderRoute(route) {
    var container = document.getElementById('main-content');
    clear(container);
    if (route === 'overview') renderOverview(container);
    else if (route === 'jobs') renderJobs(container);
    else if (route === 'resumes') renderResumes(container);
    else if (route === 'rankings') renderRankings(container);
  }

  /* ---------- View: Overview ---------- */
  function renderOverview(container) {
    var parsedCount = state.resumes.filter(function (r) { return r.status === 'PARSED'; }).length;
    var pendingCount = state.resumes.filter(function (r) { return r.status === 'PENDING'; }).length;
    var bestScore = 0;
    Object.keys(state.rankingsByJob).forEach(function (jobId) {
      var list = state.rankingsByJob[jobId] || [];
      if (list.length > 0 && Number(list[0].totalScore) > bestScore) {
        bestScore = Number(list[0].totalScore);
      }
    });

    container.appendChild(buildHeader(
      'Overview',
      'Pipeline health, active job postings, and candidate parsing progress.',
      state.role === 'RECRUITER'
        ? primaryButton('add', 'New job', openNewJobDialog)
        : primaryButton('upload_file', 'Upload resume', openUploadResumeDialog)
    ));

    var kpis = el('section', 'grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-lg');
    kpis.appendChild(kpiCard('Open jobs', String(state.jobs.length), 'work'));
    kpis.appendChild(kpiCard('Parsed resumes', String(parsedCount), 'check_circle'));
    kpis.appendChild(kpiCard('Pending queue', String(pendingCount), 'schedule'));
    kpis.appendChild(kpiCard('Top match score', bestScore > 0 ? bestScore.toFixed(1) : '—', 'leaderboard'));
    container.appendChild(kpis);

    var panels = el('section', 'grid grid-cols-1 lg:grid-cols-2 gap-xl');

    // Recent jobs panel
    var jobsPanel = el('div', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-xl flex flex-col gap-md');
    jobsPanel.appendChild(el('div', 'flex items-center justify-between', [
      el('h2', 'font-headline text-headline-sm', 'Active jobs'),
      el('a', 'font-label text-label-sm text-light-primary dark:text-brand-periwinkle hover:underline', 'View all')
    ]));
    jobsPanel.querySelector('a').href = '#jobs';
    if (state.jobs.length === 0) {
      jobsPanel.appendChild(el('p', 'text-body-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'No job postings yet.'));
    } else {
      state.jobs.slice(0, 4).forEach(function (job) {
        var row = el('div', 'flex items-center justify-between py-sm border-b border-light-border dark:border-dark-border last:border-b-0', [
          el('div', 'flex flex-col', [
            el('span', 'font-label text-label-md', job.title),
            el('span', 'text-body-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', (job.requiredSkills || []).slice(0, 3).join(', ') || 'No required skills')
          ]),
          el('span', 'px-sm py-xs rounded-full bg-light-surface-subtle dark:bg-dark-surface-subtle text-label-sm', job.minExperienceYears + '+ yrs')
        ]);
        jobsPanel.appendChild(row);
      });
    }
    panels.appendChild(jobsPanel);

    // Recent resumes panel
    var resumesPanel = el('div', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-xl flex flex-col gap-md');
    resumesPanel.appendChild(el('div', 'flex items-center justify-between', [
      el('h2', 'font-headline text-headline-sm', 'Recent resumes'),
      el('a', 'font-label text-label-sm text-light-primary dark:text-brand-periwinkle hover:underline', 'View all')
    ]));
    resumesPanel.querySelector('a').href = '#resumes';
    if (state.resumes.length === 0) {
      resumesPanel.appendChild(el('p', 'text-body-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'No resumes uploaded yet.'));
    } else {
      state.resumes.slice(0, 4).forEach(function (res) {
        var row = el('div', 'flex items-center justify-between py-sm border-b border-light-border dark:border-dark-border last:border-b-0', [
          el('div', 'flex flex-col', [
            el('span', 'font-label text-label-md', res.candidateName || res.originalFilename),
            el('span', 'text-body-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', res.years !== null ? (res.years + ' yrs exp') : res.originalFilename)
          ]),
          statusChip(res.status)
        ]);
        resumesPanel.appendChild(row);
      });
    }
    panels.appendChild(resumesPanel);
    container.appendChild(panels);
  }

  function kpiCard(label, value, iconName) {
    return el('div', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-xl flex items-start justify-between gap-md', [
      el('div', 'flex flex-col gap-xs', [
        el('span', 'font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', label),
        el('span', 'font-display text-headline-lg tabular-nums', value)
      ]),
      el('span', 'p-sm rounded-md bg-light-surface-subtle dark:bg-dark-surface-subtle text-light-primary dark:text-brand-periwinkle', icon(iconName, 'text-[22px]'))
    ]);
  }

  /* ---------- View: Jobs (Matches Stitch code.html exactly) ---------- */
  function renderJobs(container) {
    var parsedCount = state.resumes.filter(function (r) { return r.status === 'PARSED'; }).length;

    container.appendChild(buildHeader(
      'Jobs',
      'Required skills drive the score most. Preferred skills add a bonus.',
      state.role === 'RECRUITER' ? primaryButton('add', 'New job', openNewJobDialog) : null
    ));

    if (state.jobs.length === 0) {
      var empty = el('div', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-2xl text-center flex flex-col items-center gap-md', [
        el('span', 'text-light-on-surface-muted dark:text-dark-on-surface-muted', icon('work_outline', 'text-[36px]')),
        el('p', 'text-body-md text-light-on-surface-muted dark:text-dark-on-surface-muted',
          state.role === 'RECRUITER'
            ? 'No job postings yet. Create your first job to start ranking candidates.'
            : 'No open jobs have been posted yet.')
      ]);
      if (state.role === 'RECRUITER') {
        empty.appendChild(primaryButton('add', 'New job', openNewJobDialog));
      }
      container.appendChild(empty);
      return;
    }

    var grid = el('section', 'grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-xl items-stretch');
    grid.setAttribute('aria-label', 'Open jobs');

    state.jobs.forEach(function (job) {
      var rankings = state.rankingsByJob[job.id] || [];
      var topScoreText = rankings.length > 0
        ? ('Top score ' + Number(rankings[0].totalScore).toFixed(0))
        : 'Not matched yet';

      var card = el('article', 'h-full bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-xl flex flex-col justify-between gap-lg transition-colors duration-state-change hover:border-light-primary dark:hover:border-dark-primary');

      var topBody = el('div', 'flex flex-col gap-md');
      topBody.appendChild(el('div', 'flex items-start justify-between gap-sm', [
        el('h2', 'font-headline text-headline-sm text-light-on-surface dark:text-dark-on-surface', job.title),
        el('span', 'inline-flex items-center px-sm py-xs rounded-full bg-light-surface-subtle dark:bg-dark-surface-subtle text-light-on-surface-muted dark:text-dark-on-surface-muted font-label text-label-sm shrink-0', job.minExperienceYears + '+ yrs')
      ]));

      topBody.appendChild(el('p', 'font-body text-body-sm text-light-on-surface-muted dark:text-dark-on-surface-muted line-clamp-2', job.description));

      var reqWrap = el('div', 'flex flex-col gap-xs', [
        el('span', 'font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'Required'),
        skillChipsRow(job.requiredSkills, true)
      ]);
      topBody.appendChild(reqWrap);

      var prefWrap = el('div', 'flex flex-col gap-xs', [
        el('span', 'font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'Preferred'),
        skillChipsRow(job.preferredSkills, false)
      ]);
      topBody.appendChild(prefWrap);
      card.appendChild(topBody);

      var footer = el('footer', 'pt-md border-t border-light-border dark:border-dark-border flex flex-col gap-sm');
      footer.appendChild(el('span', 'font-body text-body-sm text-light-on-surface-muted dark:text-dark-on-surface-muted tabular-nums',
        parsedCount + ' parsed · ' + topScoreText));

      if (state.role === 'RECRUITER') {
        var btnRow = el('div', 'flex gap-sm');
        var viewBtn = el('button', 'flex-1 inline-flex items-center justify-center px-md py-sm rounded-button bg-light-surface dark:bg-dark-surface text-light-on-surface dark:text-dark-on-surface border border-light-border dark:border-dark-border font-label text-label-md hover:bg-light-surface-subtle dark:hover:bg-dark-surface-subtle transition-colors duration-state-change', 'View rankings');
        viewBtn.type = 'button';
        viewBtn.addEventListener('click', function () {
          state.selectedJobId = job.id;
          window.location.hash = '#rankings?jobId=' + job.id;
        });
        btnRow.appendChild(viewBtn);

        var delBtn = el('button', 'inline-flex items-center justify-center px-sm py-sm rounded-button border border-light-border dark:border-dark-border text-light-on-surface-muted dark:text-dark-on-surface-muted hover:text-error hover:border-error/40 transition-colors', icon('delete_outline', 'text-[18px]'));
        delBtn.type = 'button';
        delBtn.setAttribute('aria-label', 'Delete ' + job.title);
        delBtn.addEventListener('click', function () {
          apiFetch('/api/jobs/' + job.id, { method: 'DELETE' }).then(function () {
            showToast('Deleted job "' + job.title + '".', false);
            loadDataAndRender();
          }).catch(function (err) {
            showToast(err.message, true);
          });
        });
        btnRow.appendChild(delBtn);
        footer.appendChild(btnRow);
      }

      card.appendChild(footer);
      grid.appendChild(card);
    });

    container.appendChild(grid);
  }

  function skillChipsRow(skills, bordered) {
    var row = el('div', 'flex flex-wrap gap-xs');
    if (!skills || skills.length === 0) {
      row.appendChild(el('span', 'text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'None'));
      return row;
    }
    var chipClass = bordered
      ? 'px-sm py-xs rounded-chip bg-light-surface-subtle dark:bg-dark-surface-subtle border border-light-border dark:border-dark-border text-light-on-surface dark:text-dark-on-surface font-label text-label-sm'
      : 'px-sm py-xs rounded-chip bg-light-surface-subtle dark:bg-dark-surface-subtle text-light-on-surface-muted dark:text-dark-on-surface-muted font-label text-label-sm';
    skills.forEach(function (s) {
      row.appendChild(el('span', chipClass, s));
    });
    return row;
  }

  /* ---------- View: Resumes ---------- */
  function renderResumes(container) {
    container.appendChild(buildHeader(
      'Resumes',
      'Uploaded PDF, DOCX, and DOC files are validated via Tika and parsed asynchronously through Kafka.',
      primaryButton('upload_file', 'Upload resume', openUploadResumeDialog)
    ));

    if (state.resumes.length === 0) {
      var empty = el('div', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-2xl text-center flex flex-col items-center gap-md', [
        el('span', 'text-light-on-surface-muted dark:text-dark-on-surface-muted', icon('description', 'text-[36px]')),
        el('p', 'text-body-md text-light-on-surface-muted dark:text-dark-on-surface-muted', 'No resumes uploaded yet.'),
        primaryButton('upload_file', 'Upload resume', openUploadResumeDialog)
      ]);
      container.appendChild(empty);
      return;
    }

    var card = el('section', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md overflow-hidden');
    var wrapper = el('div', 'table-wrapper');
    wrapper.setAttribute('tabindex', '0');
    wrapper.setAttribute('role', 'region');
    wrapper.setAttribute('aria-label', 'Uploaded resumes');

    var table = el('table', 'text-left');
    var thead = el('thead', 'bg-light-surface-subtle dark:bg-dark-surface-subtle border-b border-light-border dark:border-dark-border');
    thead.appendChild(el('tr', '', [
      el('th', 'px-lg py-md font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'Candidate'),
      el('th', 'px-lg py-md font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'Status'),
      el('th', 'px-lg py-md font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'Experience'),
      el('th', 'px-lg py-md font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'Extracted skills'),
      el('th', 'px-lg py-md font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted text-right', 'Actions')
    ]));
    table.appendChild(thead);

    var tbody = el('tbody', 'divide-y divide-light-border dark:divide-dark-border');
    state.resumes.forEach(function (res) {
      var tr = el('tr', 'hover:bg-light-surface-subtle/50 dark:hover:bg-dark-surface-subtle/40 transition-colors');

      var candCell = el('th', 'px-lg py-md font-normal text-left');
      candCell.appendChild(el('div', 'font-label text-label-md text-light-on-surface dark:text-dark-on-surface', res.candidateName || res.originalFilename));
      candCell.appendChild(el('div', 'font-mono text-mono-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', res.originalFilename));
      tr.appendChild(candCell);

      var statusCell = el('td', 'px-lg py-md');
      statusCell.setAttribute('data-label', 'Status');
      statusCell.appendChild(statusChip(res.status));
      if (res.failureReason) {
        statusCell.appendChild(el('div', 'text-body-sm text-error mt-xs', res.failureReason));
      }
      tr.appendChild(statusCell);

      var expCell = el('td', 'px-lg py-md font-body text-body-sm tabular-nums', res.years !== null ? (res.years + ' yrs') : '—');
      expCell.setAttribute('data-label', 'Experience');
      tr.appendChild(expCell);

      var skillsCell = el('td', 'px-lg py-md');
      skillsCell.setAttribute('data-label', 'Extracted skills');
      skillsCell.appendChild(skillChipsRow((res.skills || []).slice(0, 6), true));
      tr.appendChild(skillsCell);

      var actCell = el('td', 'px-lg py-md text-right');
      actCell.setAttribute('data-label', 'Actions');
      var delBtn = el('button', 'inline-flex items-center gap-xs px-sm py-xs rounded-button border border-light-border dark:border-dark-border text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted hover:text-error hover:border-error/40', [
        icon('delete_outline', 'text-[16px]'),
        el('span', '', 'Delete')
      ]);
      delBtn.type = 'button';
      delBtn.addEventListener('click', function () {
        apiFetch('/api/resumes/' + res.id, { method: 'DELETE' }).then(function () {
          showToast('Resume removed from storage and database.', false);
          loadDataAndRender();
        }).catch(function (err) {
          showToast(err.message, true);
        });
      });
      actCell.appendChild(delBtn);
      tr.appendChild(actCell);

      tbody.appendChild(tr);
    });

    table.appendChild(tbody);
    wrapper.appendChild(table);
    card.appendChild(wrapper);
    container.appendChild(card);
  }

  function statusChip(status) {
    var map = {
      PARSED: 'bg-success-bg text-on-success-bg',
      PENDING: 'bg-warning-bg text-on-warning-bg',
      FAILED: 'bg-error-bg text-on-error-bg'
    };
    return el('span', 'inline-flex items-center px-sm py-xs rounded-full font-label text-label-sm ' + (map[status] || 'bg-light-surface-subtle'), status);
  }

  /* ---------- View: Rankings ---------- */
  function renderRankings(container) {
    if (state.role !== 'RECRUITER') {
      container.appendChild(buildHeader('Rankings', 'Candidate rankings are restricted to recruiter accounts.', null));
      return;
    }

    var jobSelect = el('select', 'px-md py-sm rounded-button border border-light-border dark:border-dark-border bg-light-surface dark:bg-dark-surface font-label text-label-md');
    jobSelect.setAttribute('aria-label', 'Select job for rankings');
    state.jobs.forEach(function (job) {
      var opt = el('option', '', job.title);
      opt.value = String(job.id);
      if (job.id === state.selectedJobId) opt.selected = true;
      jobSelect.appendChild(opt);
    });
    jobSelect.addEventListener('change', function () {
      state.selectedJobId = Number(jobSelect.value);
      renderRoute('rankings');
    });

    var runBtn = primaryButton('play_arrow', 'Run matching', function () {
      if (!state.selectedJobId) return;
      runBtn.disabled = true;
      apiFetch('/api/jobs/' + state.selectedJobId + '/match', { method: 'POST' })
        .then(function (res) {
          showToast('Scored ' + res.processed + ' parsed resume(s).', false);
          return apiFetch('/api/jobs/' + state.selectedJobId + '/rankings');
        })
        .then(function (rankings) {
          state.rankingsByJob[state.selectedJobId] = rankings || [];
          renderRoute('rankings');
        })
        .catch(function (err) {
          showToast(err.message, true);
        })
        .finally(function () {
          runBtn.disabled = false;
        });
    });

    var actions = el('div', 'flex flex-wrap items-center gap-sm', state.jobs.length > 0 ? [jobSelect, runBtn] : []);
    container.appendChild(buildHeader(
      'Rankings',
      'Explainable weighted candidate scoring across skills, experience, education, and text similarity.',
      actions
    ));

    if (state.jobs.length === 0) {
      container.appendChild(el('div', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-2xl text-center text-body-md text-light-on-surface-muted dark:text-dark-on-surface-muted',
        'Create a job posting first to run candidate matching.'));
      return;
    }

    // Score legend using exact Stitch color tokens
    var legend = el('div', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md px-lg py-md flex flex-wrap items-center gap-lg', [
      legendItem('bg-score-required', 'Required skills (45)'),
      legendItem('bg-score-preferred', 'Preferred skills (15)'),
      legendItem('bg-score-experience', 'Experience (20)'),
      legendItem('bg-score-education', 'Education (10)'),
      legendItem('bg-score-similarity', 'Text similarity (10)')
    ]);
    container.appendChild(legend);

    var rankings = state.rankingsByJob[state.selectedJobId] || [];
    if (rankings.length === 0) {
      container.appendChild(el('div', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-2xl text-center text-body-md text-light-on-surface-muted dark:text-dark-on-surface-muted',
        'No rankings recorded yet for this job. Click "Run matching" to score parsed resumes.'));
      return;
    }

    var list = el('section', 'flex flex-col gap-lg');
    rankings.forEach(function (item, index) {
      var b = item.breakdown || {};
      var req = b.requiredSkills || { score: 0, matched: [], missing: [] };
      var pref = b.preferredSkills || { score: 0, matched: [], missing: [] };
      var exp = b.experience || { score: 0, candidateYears: null, required: 0 };
      var edu = b.education || { score: 0 };
      var sim = b.textSimilarity || { score: 0 };

      var card = el('article', 'bg-light-surface dark:bg-dark-surface border border-light-border dark:border-dark-border rounded-md p-xl flex flex-col gap-md');

      var top = el('div', 'flex flex-wrap items-center justify-between gap-md', [
        el('div', 'flex items-center gap-md', [
          el('span', 'w-8 h-8 rounded-full bg-light-surface-subtle dark:bg-dark-surface-subtle font-mono text-mono-sm flex items-center justify-center', '#' + (index + 1)),
          el('div', 'flex flex-col', [
            el('h2', 'font-headline text-headline-sm', item.candidateName),
            el('span', 'text-body-sm text-light-on-surface-muted dark:text-dark-on-surface-muted',
              'Exp: ' + (exp.candidateYears !== null ? exp.candidateYears + ' yrs' : 'N/A') + ' (req ' + exp.required + ' yrs)')
          ])
        ]),
        el('div', 'flex items-baseline gap-xs', [
          el('span', 'font-display text-headline-lg font-bold tabular-nums text-light-primary dark:text-brand-periwinkle', Number(item.totalScore).toFixed(1)),
          el('span', 'font-mono text-mono-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', '/ 100')
        ])
      ]);
      card.appendChild(top);

      // Stacked proportional bar
      var barTrack = el('div', 'w-full h-3 rounded-full bg-score-track dark:bg-dark-surface-subtle overflow-hidden flex');
      barTrack.appendChild(barSegment('bg-score-required', req.score, 'Required: ' + req.score));
      barTrack.appendChild(barSegment('bg-score-preferred', pref.score, 'Preferred: ' + pref.score));
      barTrack.appendChild(barSegment('bg-score-experience', exp.score, 'Experience: ' + exp.score));
      barTrack.appendChild(barSegment('bg-score-education', edu.score, 'Education: ' + edu.score));
      barTrack.appendChild(barSegment('bg-score-similarity', sim.score, 'Similarity: ' + sim.score));
      card.appendChild(barTrack);

      // Component scores + matched/missing details
      var breakdownGrid = el('div', 'grid grid-cols-1 md:grid-cols-2 gap-md pt-sm border-t border-light-border dark:border-dark-border');
      breakdownGrid.appendChild(skillBreakdownBlock('Required skills (' + Number(req.score).toFixed(1) + ' / 45)', req.matched, req.missing));
      breakdownGrid.appendChild(skillBreakdownBlock('Preferred skills (' + Number(pref.score).toFixed(1) + ' / 15)', pref.matched, pref.missing));
      card.appendChild(breakdownGrid);

      var subMetrics = el('div', 'flex flex-wrap gap-lg font-mono text-mono-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', [
        el('span', '', 'Experience: ' + Number(exp.score).toFixed(1) + '/20'),
        el('span', '', 'Education: ' + Number(edu.score).toFixed(1) + '/10'),
        el('span', '', 'Text Similarity: ' + Number(sim.score).toFixed(1) + '/10')
      ]);
      card.appendChild(subMetrics);

      list.appendChild(card);
    });

    container.appendChild(list);
  }

  function legendItem(dotClass, label) {
    return el('div', 'inline-flex items-center gap-sm font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', [
      el('span', 'w-3 h-3 rounded-sm ' + dotClass),
      el('span', '', label)
    ]);
  }

  function barSegment(colorClass, value, title) {
    var seg = el('div', colorClass + ' h-full transition-all duration-surface-enter');
    seg.style.width = Math.max(0, Math.min(100, Number(value) || 0)) + '%';
    seg.title = title;
    return seg;
  }

  function skillBreakdownBlock(title, matched, missing) {
    var box = el('div', 'flex flex-col gap-xs');
    box.appendChild(el('span', 'font-label text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', title));
    var chips = el('div', 'flex flex-wrap gap-xs');
    (matched || []).forEach(function (s) {
      chips.appendChild(el('span', 'px-sm py-xs rounded-chip bg-success-bg text-on-success-bg font-label text-label-sm', s));
    });
    (missing || []).forEach(function (s) {
      chips.appendChild(el('span', 'px-sm py-xs rounded-chip bg-error-bg text-on-error-bg font-label text-label-sm', '− ' + s));
    });
    if ((matched || []).length === 0 && (missing || []).length === 0) {
      chips.appendChild(el('span', 'text-label-sm text-light-on-surface-muted dark:text-dark-on-surface-muted', 'No skills specified'));
    }
    box.appendChild(chips);
    return box;
  }

  /* ---------- Shared Header & Buttons ---------- */
  function buildHeader(title, subtitle, rightControl) {
    var header = el('header', 'flex flex-wrap items-end justify-between gap-lg');
    var left = el('div', 'flex flex-col gap-xs', [
      el('h1', 'font-display text-display-lg-mobile md:text-display-lg text-light-on-surface dark:text-dark-on-surface', title),
      el('p', 'font-body text-body-md text-light-on-surface-muted dark:text-dark-on-surface-muted', subtitle)
    ]);
    header.appendChild(left);
    if (rightControl) header.appendChild(rightControl);
    return header;
  }

  function primaryButton(iconName, label, onClick) {
    var btn = el('button', 'inline-flex items-center justify-center gap-sm px-lg py-sm rounded-button bg-light-primary dark:bg-dark-primary text-light-on-primary dark:text-dark-on-primary font-label text-label-lg hover:opacity-90 transition-opacity duration-state-change', [
      icon(iconName, 'text-[18px]'),
      el('span', '', label)
    ]);
    btn.type = 'button';
    btn.addEventListener('click', onClick);
    return btn;
  }

  /* ---------- Modals: New Job & Upload Resume ---------- */
  function openNewJobDialog() {
    var dialog = document.getElementById('new-job-dialog');
    var err = document.getElementById('new-job-error');
    err.classList.add('hidden');
    document.getElementById('new-job-form').reset();
    dialog.showModal();
  }

  function openUploadResumeDialog() {
    var dialog = document.getElementById('upload-resume-dialog');
    var err = document.getElementById('upload-resume-error');
    err.classList.add('hidden');
    document.getElementById('upload-resume-form').reset();
    dialog.showModal();
  }

  function splitCsv(raw) {
    return (raw || '')
      .split(',')
      .map(function (s) { return s.trim(); })
      .filter(function (s) { return s.length > 0; });
  }

  /* ---------- Event Wiring ---------- */
  document.addEventListener('DOMContentLoaded', function () {
    syncThemeUI();
    installDialogLightDismissFallback();

    document.getElementById('theme-toggle').addEventListener('click', toggleTheme);
    document.getElementById('auth-theme-toggle').addEventListener('click', toggleTheme);
    document.getElementById('sign-out-btn').addEventListener('click', signOut);

    document.getElementById('tab-login').addEventListener('click', function () { switchAuthMode('login'); });
    document.getElementById('tab-register').addEventListener('click', function () { switchAuthMode('register'); });
    document.getElementById('auth-form').addEventListener('submit', handleAuthSubmit);
    var demoBtn = document.getElementById('demo-launch-btn');
    if (demoBtn) demoBtn.addEventListener('click', startDemoMode);

    var newJobDialog = document.getElementById('new-job-dialog');
    document.getElementById('close-new-job').addEventListener('click', function () { newJobDialog.close(); });
    document.getElementById('cancel-new-job').addEventListener('click', function () { newJobDialog.close(); });
    document.getElementById('new-job-form').addEventListener('submit', function (e) {
      e.preventDefault();
      var err = document.getElementById('new-job-error');
      var submit = document.getElementById('submit-new-job');
      err.classList.add('hidden');
      submit.disabled = true;

      var payload = {
        title: document.getElementById('job-title').value.trim(),
        description: document.getElementById('job-desc').value.trim(),
        minExperienceYears: Number(document.getElementById('job-exp').value || 0),
        minEducationLevel: Number(document.getElementById('job-edu').value || 0),
        requiredSkills: splitCsv(document.getElementById('job-req-skills').value),
        preferredSkills: splitCsv(document.getElementById('job-pref-skills').value)
      };

      apiFetch('/api/jobs', { method: 'POST', body: JSON.stringify(payload) })
        .then(function (created) {
          newJobDialog.close();
          state.selectedJobId = created.id;
          showToast('Created job "' + created.title + '".', false);
          loadDataAndRender();
        })
        .catch(function (ex) {
          err.textContent = ex.message;
          err.classList.remove('hidden');
        })
        .finally(function () {
          submit.disabled = false;
        });
    });

    var uploadDialog = document.getElementById('upload-resume-dialog');
    document.getElementById('close-upload-resume').addEventListener('click', function () { uploadDialog.close(); });
    document.getElementById('cancel-upload-resume').addEventListener('click', function () { uploadDialog.close(); });
    document.getElementById('upload-resume-form').addEventListener('submit', function (e) {
      e.preventDefault();
      var err = document.getElementById('upload-resume-error');
      var submit = document.getElementById('submit-upload-resume');
      var fileInput = document.getElementById('resume-file');
      err.classList.add('hidden');

      if (!fileInput.files || fileInput.files.length === 0) {
        err.textContent = 'Please select a PDF, DOCX, or DOC file.';
        err.classList.remove('hidden');
        return;
      }

      var formData = new FormData();
      formData.append('file', fileInput.files[0]);
      submit.disabled = true;

      apiFetch('/api/resumes', { method: 'POST', body: formData })
        .then(function () {
          uploadDialog.close();
          showToast('Resume uploaded! Parsing in background...', false);
          window.location.hash = '#resumes';
          loadDataAndRender();
        })
        .catch(function (ex) {
          err.textContent = ex.message;
          err.classList.remove('hidden');
        })
        .finally(function () {
          submit.disabled = false;
        });
    });

    window.addEventListener('hashchange', function () {
      hideToast();
      if (state.token) {
        var route = parseRoute();
        updateSidebarNav(route);
        renderRoute(route);
      }
    });

    if (window.location.search.indexOf('demo=1') !== -1) {
      startDemoMode();
    } else {
      renderApp();
    }
  });
})();
