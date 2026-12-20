<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { Quit, WindowMinimise, WindowToggleMaximise } from '../wailsjs/runtime/runtime';

const backendUrl = ref('http://127.0.0.1:8788');
const isDark = ref(localStorage.getItem('panelwin_theme') === 'dark');
const ports = ref([]);
const selectedPort = ref('');
const selectedBaud = ref(0);
const activeTab = ref('telemetry');
const rawCmd = ref('ATRV');
const busy = ref(false);
const errorMsg = ref('');

const state = ref({
  connected: false,
  sim_mode: false,
  port: '',
  baudrate: 0,
  adapter_id: '',
  protocol: 'ISO 15765-4 CAN (11-bit 500k)',
  ecu_online: false,
  status_text: 'INICIANDO BACKEND PYTHON...',
  vin: '--',
  mil_on: false,
  dtc_count: 0,
  confirmed_dtcs: [],
  pending_dtcs: [],
  metrics: {
    coolant_c: null,
    rpm: null,
    speed_kmh: null,
    load_pct: null,
    iat_c: null,
    tps_pct: null,
    timing_deg: null,
    maf_gs: null,
    stft_b1: null,
    ltft_b1: null,
    stft_b2: null,
    ltft_b2: null,
    battery_v: null,
    thermal_zone: 'SIN SEÑAL',
    updated_at: null,
  },
  temp_history: [],
  logs: [],
});

let pollTimer = null;

function toggleTheme() {
  isDark.value = !isDark.value;
  localStorage.setItem('panelwin_theme', isDark.value ? 'dark' : 'light');
}

function minimizeWin() {
  if (window.go?.main?.App?.MinimizeWindow) {
    window.go.main.App.MinimizeWindow();
  } else {
    WindowMinimise();
  }
}

function toggleMaxWin() {
  if (window.go?.main?.App?.ToggleMaximizeWindow) {
    window.go.main.App.ToggleMaximizeWindow();
  } else {
    WindowToggleMaximise();
  }
}

function closeWin() {
  if (window.go?.main?.App?.CloseWindow) {
    window.go.main.App.CloseWindow();
  } else {
    Quit();
  }
}

async function api(path, options = {}) {
  const res = await fetch(`${backendUrl.value}${path}`, {
    headers: { 'Content-Type': 'application/json' },
    ...options,
  });
  const data = await res.json();
  if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
  return data;
}

async function refreshPorts() {
  try {
    const data = await api('/api/ports');
    ports.value = data.ports || [];
    if (!selectedPort.value && ports.value.length > 0) {
      selectedPort.value = ports.value[0].port;
    }
  } catch (err) {
    errorMsg.value = err.message;
  }
}

async function refreshState() {
  try {
    state.value = await api('/api/state');
    errorMsg.value = '';
  } catch (err) {
    errorMsg.value = `Backend Python desconectado (${err.message})`;
  }
}

async function connectAdapter() {
  if (!selectedPort.value) return;
  busy.value = true;
  errorMsg.value = '';
  try {
    state.value = await api('/api/connect', {
      method: 'POST',
      body: JSON.stringify({
        port: selectedPort.value,
        baudrate: Number(selectedBaud.value),
      }),
    });
  } catch (err) {
    errorMsg.value = err.message;
  } finally {
    busy.value = false;
  }
}

async function disconnectAdapter() {
  busy.value = true;
  errorMsg.value = '';
  try {
    state.value = await api('/api/disconnect', { method: 'POST', body: '{}' });
  } catch (err) {
    errorMsg.value = err.message;
  } finally {
    busy.value = false;
  }
}

async function toggleSimulator() {
  busy.value = true;
  errorMsg.value = '';
  try {
    state.value = await api('/api/sim', {
      method: 'POST',
      body: JSON.stringify({ enabled: !state.value.sim_mode }),
    });
  } catch (err) {
    errorMsg.value = err.message;
  } finally {
    busy.value = false;
  }
}

async function readDtcs() {
  busy.value = true;
  errorMsg.value = '';
  try {
    state.value = await api('/api/dtc/read', { method: 'POST', body: '{}' });
  } catch (err) {
    errorMsg.value = err.message;
  } finally {
    busy.value = false;
  }
}

async function clearDtcs() {
  if (!window.confirm('¿Borrar códigos DTC y apagar Check Engine (Modo 04) en la Vitara?')) {
    return;
  }
  busy.value = true;
  errorMsg.value = '';
  try {
    state.value = await api('/api/dtc/clear', { method: 'POST', body: '{}' });
  } catch (err) {
    errorMsg.value = err.message;
  } finally {
    busy.value = false;
  }
}

async function sendRawCommand() {
  if (!rawCmd.value.trim()) return;
  busy.value = true;
  errorMsg.value = '';
  try {
    await api('/api/raw', {
      method: 'POST',
      body: JSON.stringify({ cmd: rawCmd.value }),
    });
    await refreshState();
  } catch (err) {
    errorMsg.value = err.message;
  } finally {
    busy.value = false;
  }
}

const tempColor = computed(() => {
  const t = state.value.metrics.coolant_c;
  if (t === null || t === undefined) return 'var(--muted)';
  if (t <= 59) return 'var(--cyan)';
  if (t <= 79) return 'var(--gold)';
  if (t <= 97) return 'var(--mint)';
  return 'var(--magenta)';
});

const tempDashOffset = computed(() => {
  const circ = 2 * Math.PI * 76;
  const t = state.value.metrics.coolant_c;
  if (t === null || t === undefined) return circ;
  const pct = Math.max(0, Math.min(1, (t - 20) / 105));
  return circ * (1 - pct * 0.75);
});

const rpmDashOffset = computed(() => {
  const circ = 2 * Math.PI * 76;
  const rpm = state.value.metrics.rpm;
  if (rpm === null || rpm === undefined) return circ;
  const pct = Math.max(0, Math.min(1, rpm / 7000));
  return circ * (1 - pct * 0.75);
});

const rpmColor = computed(() => {
  const rpm = state.value.metrics.rpm;
  if (rpm === null || rpm === undefined) return 'var(--muted)';
  if (rpm >= 5800) return 'var(--magenta)';
  if (rpm >= 4000) return 'var(--gold)';
  return 'var(--cyan)';
});

const tempChartPoints = computed(() => {
  const hist = state.value.temp_history || [];
  if (hist.length < 2) return '';
  const w = 520;
  const h = 130;
  return hist
    .map((pt, idx) => {
      const x = (idx / Math.max(1, hist.length - 1)) * w;
      const clamped = Math.max(20, Math.min(120, pt.temp));
      const y = h - ((clamped - 20) / 100) * h;
      return `${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .join(' ');
});

const fmt = (val, unit = '') =>
  val === null || val === undefined ? '--' : `${val}${unit}`;

onMounted(async () => {
  try {
    if (window.go?.main?.App?.GetBackendUrl) {
      backendUrl.value = await window.go.main.App.GetBackendUrl();
    }
  } catch {
    // fallback a 127.0.0.1:8788
  }
  await refreshPorts();
  await refreshState();
  pollTimer = setInterval(refreshState, 400);
});

onUnmounted(() => {
  if (pollTimer) clearInterval(pollTimer);
});
</script>

<template>
  <div :class="['window-frame', isDark ? 'theme-dark' : 'theme-light']">
    <!-- CUSTOM WINDOWS TITLE BAR (DRAGGABLE) -->
    <div class="win-titlebar" style="--wails-draggable: drag" @dblclick="toggleMaxWin">
      <div class="win-title-left">
        <svg viewBox="0 0 24 24" class="hld-gem">
          <polygon points="12,2 22,12 12,22 2,12" fill="none" stroke="var(--magenta)" stroke-width="2" />
          <polygon points="12,6 18,12 12,18 6,12" fill="var(--cyan)" />
          <polygon points="12,9.5 14.5,12 12,14.5 9.5,12" fill="var(--bg)" />
        </svg>
        <span class="win-name">LILYXM7</span>
        <span class="win-sep">◆</span>
        <span class="win-sub">GRAND VITARA 2008 V6 2.7L</span>
      </div>

      <div class="win-right" style="--wails-draggable: no-drag">
        <button class="theme-pill" @click="toggleTheme" title="Cambiar entre Light y Dark">
          {{ isDark ? '☀ LIGHT' : '☾ DARK' }}
        </button>

        <div class="win-controls">
          <button class="win-btn" @click="minimizeWin" title="Minimizar" aria-label="Minimizar">
            —
          </button>
          <button class="win-btn" @click="toggleMaxWin" title="Maximizar / Restaurar" aria-label="Maximizar">
            □
          </button>
          <button class="win-btn close" @click="closeWin" title="Cerrar" aria-label="Cerrar">
            ✕
          </button>
        </div>
      </div>
    </div>

    <div class="shell">
      <!-- FLAT HLD TOOLBAR -->
      <header class="flat-card topbar">
        <div class="brand">
          <div class="status-row">
            <span class="dot" :class="{ online: state.ecu_online, sim: state.sim_mode }"></span>
            <span class="status-txt">{{ state.status_text }}</span>
          </div>
          <div class="subline">
            <span>VIN: {{ state.vin }}</span>
            <span class="sep">·</span>
            <span>{{ state.adapter_id || 'SIN ADAPTADOR' }}</span>
          </div>
        </div>

        <div class="controls">
          <div class="mil-badge" :class="{ active: state.mil_on }">
            MIL {{ state.mil_on ? `ON (${state.dtc_count})` : 'OFF' }}
          </div>

          <select v-model="selectedPort" class="flat-select" :disabled="state.connected || busy">
            <option value="" disabled>Puerto COM</option>
            <option v-for="p in ports" :key="p.port" :value="p.port">{{ p.port }}</option>
          </select>

          <select v-model="selectedBaud" class="flat-select" :disabled="state.connected || busy">
            <option :value="0">AUTO BAUD</option>
            <option :value="115200">115200 (vLinker)</option>
            <option :value="38400">38400 (ELM327)</option>
          </select>

          <button class="flat-btn" @click="refreshPorts" :disabled="busy" title="Actualizar puertos">
            ↻ COM
          </button>

          <button
            v-if="!state.connected"
            class="flat-btn"
            @click="connectAdapter"
            :disabled="!selectedPort || busy"
          >
            CONECTAR OBD
          </button>
          <button
            v-else
            class="flat-btn magenta"
            @click="disconnectAdapter"
            :disabled="busy"
          >
            DESCONECTAR
          </button>

          <button class="flat-btn gold" @click="toggleSimulator" :disabled="busy">
            {{ state.sim_mode ? 'PARAR SIM' : 'SIM VITARA' }}
          </button>
        </div>
      </header>

      <div v-if="errorMsg" class="error-banner">
        ◆ {{ errorMsg }}
      </div>

      <!-- FLAT TABS -->
      <nav class="tabs">
        <button :class="['tab-btn', { active: activeTab === 'telemetry' }]" @click="activeTab = 'telemetry'">
          ◆ TELEMETRÍA EN VIVO
        </button>
        <button :class="['tab-btn', { active: activeTab === 'dtc' }]" @click="activeTab = 'dtc'">
          ◆ ESCÁNER DTC ({{ state.confirmed_dtcs.length + state.pending_dtcs.length }})
        </button>
        <button :class="['tab-btn', { active: activeTab === 'terminal' }]" @click="activeTab = 'terminal'">
          ◆ TERMINAL AT & LOGS
        </button>
      </nav>

      <!-- TAB 1: TELEMETRY -->
      <main v-if="activeTab === 'telemetry'" class="grid-telemetry">
        <section class="flat-card gauge-card">
          <div class="card-head">
            <span>REFRIGERANTE (01 05)</span>
            <span class="zone-pill" :style="{ color: tempColor, borderColor: tempColor }">
              {{ state.metrics.thermal_zone }}
            </span>
          </div>
          <div class="gauge-wrap">
            <svg viewBox="0 0 180 180" class="radial">
              <circle cx="90" cy="90" r="76" class="track" stroke-dasharray="358 478" />
              <circle
                cx="90"
                cy="90"
                r="76"
                class="arc"
                :stroke="tempColor"
                stroke-dasharray="478"
                :stroke-dashoffset="tempDashOffset"
              />
            </svg>
            <div class="gauge-center">
              <div class="gauge-val" :style="{ color: tempColor }">
                {{ fmt(state.metrics.coolant_c, '°C') }}
              </div>
              <div class="gauge-sub">TERMOSTATO 82°C · ALERTA 98°C</div>
            </div>
          </div>
        </section>

        <section class="flat-card gauge-card">
          <div class="card-head">
            <span>MOTOR V6 2.7L (01 0C)</span>
            <span class="zone-pill">{{ fmt(state.metrics.speed_kmh, ' km/h') }}</span>
          </div>
          <div class="gauge-wrap">
            <svg viewBox="0 0 180 180" class="radial">
              <circle cx="90" cy="90" r="76" class="track" stroke-dasharray="358 478" />
              <circle
                cx="90"
                cy="90"
                r="76"
                class="arc"
                :stroke="rpmColor"
                stroke-dasharray="478"
                :stroke-dashoffset="rpmDashOffset"
              />
            </svg>
            <div class="gauge-center">
              <div class="gauge-val" :style="{ color: rpmColor }">
                {{ fmt(state.metrics.rpm) }}
              </div>
              <div class="gauge-sub">RPM · CARGA {{ fmt(state.metrics.load_pct, '%') }}</div>
            </div>
          </div>
        </section>

        <section class="flat-card chart-card">
          <div class="card-head">
            <span>CURVA TÉRMICA (20°C – 120°C)</span>
            <span class="muted">{{ state.metrics.updated_at || '--:--:--' }}</span>
          </div>
          <div class="chart-box">
            <svg viewBox="0 0 520 130" preserveAspectRatio="none" class="spark">
              <line x1="0" y1="29.9" x2="520" y2="29.9" stroke="var(--magenta)" stroke-opacity="0.45" stroke-dasharray="4 4" />
              <line x1="0" y1="49.4" x2="520" y2="49.4" stroke="var(--mint)" stroke-opacity="0.45" stroke-dasharray="4 4" />
              <polyline
                v-if="tempChartPoints"
                fill="none"
                :stroke="tempColor"
                stroke-width="2.5"
                :points="tempChartPoints"
              />
            </svg>
            <div class="chart-labels">
              <span>120°C</span>
              <span class="magenta-txt">97°C ALERTA</span>
              <span class="mint-txt">82°C TERM.</span>
              <span>20°C</span>
            </div>
          </div>
        </section>

        <section class="flat-card matrix-card">
          <div class="card-head">
            <span>SENSORES N27A V6 · BANCO 1 & BANCO 2</span>
            <span class="muted">{{ state.protocol }}</span>
          </div>
          <div class="stat-grid">
            <div class="stat-box">
              <div class="stat-lbl">ADMISIÓN (01 0F)</div>
              <div class="stat-num">{{ fmt(state.metrics.iat_c, ' °C') }}</div>
            </div>
            <div class="stat-box">
              <div class="stat-lbl">ACELERADOR TPS (01 11)</div>
              <div class="stat-num">{{ fmt(state.metrics.tps_pct, ' %') }}</div>
            </div>
            <div class="stat-box">
              <div class="stat-lbl">AVANCE ENCENDIDO (01 0E)</div>
              <div class="stat-num">{{ fmt(state.metrics.timing_deg, ' °') }}</div>
            </div>
            <div class="stat-box">
              <div class="stat-lbl">FLUJO MAF (01 10)</div>
              <div class="stat-num">{{ fmt(state.metrics.maf_gs, ' g/s') }}</div>
            </div>
            <div class="stat-box">
              <div class="stat-lbl">BATERÍA (ATRV)</div>
              <div class="stat-num gold-txt">{{ fmt(state.metrics.battery_v, ' V') }}</div>
            </div>
            <div class="stat-box">
              <div class="stat-lbl">STFT / LTFT BANCO 1</div>
              <div class="stat-num">{{ fmt(state.metrics.stft_b1, '%') }} / {{ fmt(state.metrics.ltft_b1, '%') }}</div>
            </div>
            <div class="stat-box">
              <div class="stat-lbl">STFT / LTFT BANCO 2</div>
              <div class="stat-num">{{ fmt(state.metrics.stft_b2, '%') }} / {{ fmt(state.metrics.ltft_b2, '%') }}</div>
            </div>
            <div class="stat-box">
              <div class="stat-lbl">PUERTO ACTIVO</div>
              <div class="stat-num small">{{ state.port || '--' }} {{ state.baudrate ? `@ ${state.baudrate}` : '' }}</div>
            </div>
          </div>
        </section>
      </main>

      <!-- TAB 2: DTC SCANNER -->
      <main v-if="activeTab === 'dtc'" class="dtc-layout">
        <section class="flat-card dtc-panel">
          <div class="card-head">
            <span>CÓDIGOS DE FALLA OBD-II (MODO 03 / 07 / 04)</span>
            <div class="dtc-actions">
              <button class="flat-btn" @click="readDtcs" :disabled="!state.connected || busy">
                ESCANEAR DTC + VIN
              </button>
              <button class="flat-btn magenta" @click="clearDtcs" :disabled="!state.connected || busy">
                BORRAR DTC (MODO 04)
              </button>
            </div>
          </div>

          <div class="dtc-columns">
            <div>
              <h3 class="dtc-title magenta-txt">CONFIRMADOS (MODO 03)</h3>
              <div v-if="state.confirmed_dtcs.length === 0" class="empty-dtc">
                Sin códigos confirmados almacenados.
              </div>
              <div v-for="d in state.confirmed_dtcs" :key="d.code" class="dtc-item">
                <span class="dtc-code">{{ d.code }}</span>
                <span class="dtc-desc">{{ d.desc }}</span>
              </div>
            </div>

            <div>
              <h3 class="dtc-title gold-txt">PENDIENTES (MODO 07)</h3>
              <div v-if="state.pending_dtcs.length === 0" class="empty-dtc">
                Sin códigos pendientes.
              </div>
              <div v-for="d in state.pending_dtcs" :key="d.code" class="dtc-item warn">
                <span class="dtc-code">{{ d.code }}</span>
                <span class="dtc-desc">{{ d.desc }}</span>
              </div>
            </div>
          </div>
        </section>
      </main>

      <!-- TAB 3: TERMINAL & LOGS -->
      <main v-if="activeTab === 'terminal'" class="term-layout">
        <section class="flat-card term-panel">
          <div class="card-head">
            <span>CONSOLA DIRECTA AT / OBD-II</span>
            <div class="term-input-row">
              <input
                v-model="rawCmd"
                class="flat-input"
                placeholder="Ej: ATZ, ATRV, ATSP6, 0105..."
                @keyup.enter="sendRawCommand"
              />
              <button class="flat-btn" @click="sendRawCommand" :disabled="!state.connected || busy">
                ENVIAR
              </button>
            </div>
          </div>
          <div class="log-stream">
            <div v-for="(entry, i) in [...state.logs].reverse()" :key="i" class="log-line">
              <span class="log-ts">[{{ entry.ts }}]</span>
              <span class="log-tag">[{{ entry.tag }}]</span>
              <span class="log-msg">{{ entry.msg }}</span>
            </div>
          </div>
        </section>
      </main>
    </div>
  </div>
</template>

<style scoped>
.window-frame {
  display: flex;
  flex-direction: column;
  height: 100vh;
  width: 100vw;
  background: var(--bg);
  color: var(--text);
  border: 1px solid var(--border);
}

.win-titlebar {
  height: 38px;
  min-height: 38px;
  background: var(--titlebar-bg);
  border-bottom: 1px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-left: 12px;
  flex-shrink: 0;
  z-index: 50;
}

.win-title-left {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  letter-spacing: 0.08em;
  overflow: hidden;
  white-space: nowrap;
}

.hld-gem {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
}

.win-name {
  font-weight: 700;
  color: var(--cyan);
}

.win-sep {
  color: var(--magenta);
  font-size: 10px;
}

.win-sub {
  color: var(--muted);
  font-size: 11px;
}

.win-right {
  display: flex;
  align-items: center;
  height: 100%;
  flex-shrink: 0;
}

.theme-pill {
  margin-right: 10px;
  padding: 4px 10px;
  font-size: 11px;
  font-weight: 700;
  border-radius: 3px;
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text);
  cursor: pointer;
}

.theme-pill:hover {
  border-color: var(--magenta);
  color: var(--magenta);
}

.win-controls {
  display: flex;
  height: 100%;
  flex-shrink: 0;
}

.win-btn {
  width: 46px;
  height: 100%;
  background: transparent;
  border: none;
  border-left: 1px solid var(--border);
  color: var(--text);
  font-size: 13px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: background 0.12s ease, color 0.12s ease;
}

.win-btn:hover {
  background: var(--surface-alt);
}

.win-btn.close:hover {
  background: var(--magenta);
  color: #ffffff;
}

.shell {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  min-height: 0;
}

.topbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 14px;
  gap: 12px;
  flex-wrap: wrap;
}

.status-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--muted);
}

.dot.online { background: var(--mint); }
.dot.sim { background: var(--gold); }

.status-txt {
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.05em;
  color: var(--text);
}

.subline {
  font-size: 11px;
  color: var(--muted);
  margin-top: 3px;
  display: flex;
  gap: 8px;
}

.sep { color: var(--border); }

.controls {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.mil-badge {
  padding: 5px 10px;
  font-size: 11px;
  font-weight: 700;
  border-radius: 3px;
  border: 1px solid var(--mint);
  color: var(--mint);
  background: rgba(10, 156, 109, 0.1);
}

.mil-badge.active {
  border-color: var(--magenta);
  color: var(--magenta);
  background: rgba(224, 30, 99, 0.12);
}

.error-banner {
  background: rgba(224, 30, 99, 0.12);
  border: 1px solid var(--magenta);
  border-radius: 3px;
  color: var(--magenta);
  padding: 7px 12px;
  font-size: 12px;
  font-weight: 600;
}

.tabs {
  display: flex;
  gap: 6px;
}

.tab-btn {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 3px;
  color: var(--muted);
  padding: 7px 14px;
  font-family: inherit;
  font-weight: 600;
  font-size: 12px;
  letter-spacing: 0.06em;
  cursor: pointer;
}

.tab-btn.active {
  color: var(--magenta);
  border-color: var(--magenta);
  background: var(--surface-alt);
}

.grid-telemetry {
  flex: 1;
  display: grid;
  grid-template-columns: 1fr 1fr 1.35fr;
  grid-template-rows: auto 1fr;
  gap: 10px;
  min-height: 0;
}

.gauge-card, .chart-card {
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
}

.matrix-card {
  grid-column: 1 / -1;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
}

.card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.08em;
  color: var(--cyan);
  border-bottom: 1px solid var(--border);
  padding-bottom: 8px;
  margin-bottom: 10px;
}

.zone-pill {
  border: 1px solid var(--border);
  border-radius: 3px;
  padding: 2px 8px;
  font-size: 10px;
  font-weight: 700;
}

.gauge-wrap {
  position: relative;
  width: 176px;
  height: 176px;
  margin: auto;
}

.radial {
  width: 100%;
  height: 100%;
  transform: rotate(135deg);
}

.radial .track {
  fill: none;
  stroke: var(--track);
  stroke-width: 10;
  stroke-linecap: butt;
}

.radial .arc {
  fill: none;
  stroke-width: 10;
  stroke-linecap: butt;
  transition: stroke-dashoffset 0.25s ease, stroke 0.25s ease;
}

.gauge-center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
}

.gauge-val {
  font-size: 32px;
  font-weight: 700;
}

.gauge-sub {
  font-size: 10px;
  color: var(--muted);
  margin-top: 3px;
}

.chart-box {
  flex: 1;
  display: flex;
  background: var(--bg);
  border: 1px solid var(--border);
  border-radius: 3px;
  padding: 8px;
}

.spark {
  width: 100%;
  height: 100%;
}

.chart-labels {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  font-size: 10px;
  color: var(--muted);
  padding-left: 8px;
  min-width: 82px;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  flex: 1;
}

.stat-box {
  background: var(--bg);
  border: 1px solid var(--border);
  border-radius: 3px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.stat-lbl {
  font-size: 10px;
  color: var(--muted);
  letter-spacing: 0.06em;
}

.stat-num {
  font-size: 20px;
  font-weight: 700;
  color: var(--text);
  margin-top: 4px;
}

.stat-num.small {
  font-size: 13px;
  color: var(--cyan);
}

.gold-txt { color: var(--gold); }
.magenta-txt { color: var(--magenta); }
.mint-txt { color: var(--mint); }
.muted { color: var(--muted); font-size: 11px; }

.dtc-layout, .term-layout {
  flex: 1;
  display: flex;
  min-height: 0;
}

.dtc-panel, .term-panel {
  flex: 1;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.dtc-actions, .term-input-row {
  display: flex;
  gap: 8px;
}

.dtc-columns {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
  overflow-y: auto;
}

.dtc-title {
  font-size: 12px;
  margin-bottom: 8px;
  letter-spacing: 0.06em;
}

.empty-dtc {
  padding: 12px;
  border: 1px dashed var(--border);
  border-radius: 3px;
  color: var(--muted);
  font-size: 12px;
}

.dtc-item {
  display: flex;
  gap: 12px;
  align-items: center;
  padding: 9px 12px;
  margin-bottom: 8px;
  background: rgba(224, 30, 99, 0.08);
  border: 1px solid var(--magenta);
  border-radius: 3px;
}

.dtc-item.warn {
  background: rgba(201, 138, 0, 0.08);
  border-color: var(--gold);
}

.dtc-code {
  font-weight: 700;
  font-size: 14px;
  color: var(--gold);
  min-width: 58px;
}

.dtc-desc {
  font-size: 12px;
}

.log-stream {
  flex: 1;
  overflow-y: auto;
  background: var(--bg);
  border: 1px solid var(--border);
  border-radius: 3px;
  padding: 10px;
  font-family: "Consolas", monospace;
  font-size: 12px;
}

.log-line {
  padding: 3px 0;
  border-bottom: 1px solid var(--border);
}

.log-ts { color: var(--muted); margin-right: 8px; }
.log-tag { color: var(--cyan); font-weight: 700; margin-right: 8px; }
.log-msg { color: var(--text); }
</style>
