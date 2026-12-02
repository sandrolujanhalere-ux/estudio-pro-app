const CACHE_NAME = 'estudio-pro-v1';
const ASSETS = [
  './',
  './index.html',
  './manifest.json',
  './icon-192.png',
  './icon-512.png'
];
const ALERT_STATE_URL = './__alert_state__.json';
const FIVE_HOURS_MS = 5 * 60 * 60 * 1000;

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME)
      .then((cache) => cache.addAll(ASSETS))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) =>
        Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
      )
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  if (event.request.method !== 'GET') return;
  const url = new URL(event.request.url);
  if (url.pathname.endsWith('__alert_state__.json')) return;

  event.respondWith(
    caches.match(event.request).then((cached) => {
      const fetchPromise = fetch(event.request)
        .then((response) => {
          if (response && response.status === 200 && url.origin === self.location.origin) {
            const copy = response.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy));
          }
          return response;
        })
        .catch(() => cached);
      return cached || fetchPromise;
    })
  );
});

function isQuietHours(date = new Date()) {
  const h = date.getHours();
  return h >= 23 || h < 7;
}

async function saveAlertState(state) {
  const cache = await caches.open(CACHE_NAME);
  await cache.put(
    ALERT_STATE_URL,
    new Response(JSON.stringify(state), {
      headers: { 'Content-Type': 'application/json' }
    })
  );
}

async function loadAlertState() {
  const cache = await caches.open(CACHE_NAME);
  const res = await cache.match(ALERT_STATE_URL);
  if (!res) return null;
  try {
    return await res.json();
  } catch {
    return null;
  }
}

async function fireNotifications(urgentes = [], repasos = []) {
  if (isQuietHours()) return;

  if (urgentes.length > 0) {
    const preview = urgentes.slice(0, 3).join(', ') + (urgentes.length > 3 ? '...' : '');
    await self.registration.showNotification(`Tareas urgentes (${urgentes.length})`, {
      body: preview,
      tag: 'tareas-urgentes',
      renotify: true,
      icon: './icon-192.png',
      badge: './icon-192.png',
      data: { section: 'tareas' }
    });
  }

  if (repasos.length > 0) {
    const preview = repasos.slice(0, 3).join(', ') + (repasos.length > 3 ? '...' : '');
    await self.registration.showNotification(`Repasos de hoy (${repasos.length})`, {
      body: preview,
      tag: 'repasos-hoy',
      renotify: true,
      icon: './icon-192.png',
      badge: './icon-192.png',
      data: { section: 'repasos' }
    });
  }
}

self.addEventListener('message', (event) => {
  const { type, payload } = event.data || {};
  if (type === 'SYNC_ALERT_STATE' && payload) {
    event.waitUntil(saveAlertState(payload));
  } else if (type === 'SHOW_CYCLE_NOTIFICATIONS' && payload) {
    event.waitUntil(
      saveAlertState(payload).then(() =>
        fireNotifications(payload.urgentes || [], payload.repasos || [])
      )
    );
  }
});

self.addEventListener('periodicsync', (event) => {
  if (event.tag === 'estudio-5h-check') {
    event.waitUntil(
      (async () => {
        if (isQuietHours()) return;
        const state = await loadAlertState();
        if (!state) return;
        const now = Date.now();
        if (now - (state.lastNotifiedAt || 0) >= FIVE_HOURS_MS) {
          await fireNotifications(state.urgentes || [], state.repasos || []);
          state.lastNotifiedAt = now;
          await saveAlertState(state);
        }
      })()
    );
  }
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const section = event.notification.data?.section || 'inicio';

  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clientList) => {
      for (const client of clientList) {
        if ('focus' in client) {
          client.focus();
          client.postMessage({ type: 'OPEN_SECTION', section });
          return;
        }
      }
      if (self.clients.openWindow) {
        return self.clients.openWindow(`./index.html?sec=${encodeURIComponent(section)}`);
      }
    })
  );
});
