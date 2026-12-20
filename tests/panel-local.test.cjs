"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { once } = require("node:events");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { createPanel, selectBoard } = require("../tools/panel-local.cjs");

const native = { port: { protocol: "serial", address: "COM4", properties: { vid: "0x303A", pid: "0x1001" } } };
test("Solo acepta un puerto USB nativo único", () => {
  assert.throws(() => selectBoard({ detected_ports: [] }));
  assert.throws(() => selectBoard({ detected_ports: [native, native] }));
  assert.equal(selectBoard({ detected_ports: [native] }).port, "COM4");
});

test("La carga requiere origen local, detección y verificación", async t => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "lily-test-"));
  const fixture = path.join(dir, "cli.cjs");
  const log = path.resolve(__dirname, "../logs", "panel_" + path.basename(dir) + ".log");
  fs.writeFileSync(path.join(dir, "lilyxm7.ino.bin"), "");
  fs.writeFileSync(fixture, [
    'if (process.argv[2] === "board") console.log(' + JSON.stringify(JSON.stringify({ detected_ports: [native] })) + ');',
    'else if (process.argv[2] === "upload" && process.argv.includes("--verify") && process.argv.includes("COM4")) {',
    'console.log("Writing 80%"); process.exitCode = require("node:fs").existsSync(__dirname + "/fail") ? 1 : 0;',
    '} else process.exitCode = 2;'
  ].join("\n"));
  const server = createPanel(dir, process.execPath, [fixture]);
  t.after(() => {
    server.close();
    fs.rmSync(log, { force: true });
    fs.rmSync(dir, { force: true, recursive: true });
  });
  server.listen(0, "127.0.0.1");
  await once(server, "listening");
  const url = "http://127.0.0.1:" + server.address().port;
  const html = await (await fetch(url)).text();
  const token = html.match(/const localToken = "([a-f0-9]+)"/)[1];
  const post = (route, origin = url) => fetch(url + route, { method: "POST", headers: { Origin: origin, "X-Lily": token } });
  assert.equal((await post("/upload", "https://example.org")).status, 403);
  assert.equal((await post("/upload")).status, 409);
  assert.equal(await (await post("/detect")).text(), "COM4");
  const result = await (await post("/upload")).text();
  assert.match(result, /Writing 80%/);
  assert.match(result, /"verified":true/);
  assert.equal((await post("/upload")).status, 409);
  fs.writeFileSync(path.join(dir, "fail"), "");
  await post("/detect");
  const failed = await (await post("/upload")).text();
  assert.match(failed, /"error"/);
  assert.doesNotMatch(failed, /"verified":true/);
});

test("Conectar la placa sola espera OBD? sin activar el grabador ni enviar ATZ", async () => {
  const vm = require("node:vm");
  const html = fs.readFileSync(path.join(__dirname, "../panel-lilyxm7.html"), "utf8");
  const script = html.split("<script>")[1].split("</script>")[0];
  const elements = {};
  const element = () => ({ append() {}, setAttribute() {}, querySelectorAll: () => [] });
  const get = id => elements[id] ??= element();
  let source;
  let writes = 0;
  const port = {
    getInfo: () => ({ usbVendorId: 0x303a, usbProductId: 0x1001 }),
    async open() {}, async close() {},
    readable: new ReadableStream({ start(c) { source = c; } }),
    writable: new WritableStream({ write() { writes++; } })
  };
  vm.runInNewContext(script, {
    document: { getElementById: get, createElement: element },
    navigator: { serial: { requestPort: async () => port } },
    TextEncoder, TextDecoder, setTimeout, clearTimeout
  });
  assert.equal(get("bridge").disabled, false);
  await get("bridge").onclick();
  source.enqueue(new TextEncoder().encode("ESP-ROM:esp32s3\r\n"));
  await new Promise(resolve => setImmediate(resolve));
  assert.match(get("bridge-state").textContent, /esperando consultas/);
  source.enqueue(new TextEncoder().encode("OBD? 00000001 0105\n"));
  await new Promise(resolve => setImmediate(resolve));
  assert.match(get("bridge-state").textContent, /Lily activa/);
  assert.equal(writes, 0);
  await get("bridge").onclick();
});
