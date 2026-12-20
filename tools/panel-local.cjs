"use strict";
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const { randomBytes } = require("node:crypto");
const { execFile, spawn } = require("node:child_process");
const { promisify } = require("node:util");
const root = path.resolve(__dirname, "..");

function selectBoard(list) {
  const ports = list.detected_ports.map(item => item.port).filter(p =>
    p.protocol === "serial" && /^COM[1-9]\d*$/.test(p.address) &&
    /^0x303a$/i.test(p.properties?.vid) && /^0x1001$/i.test(p.properties?.pid));
  if (ports.length !== 1) throw new Error("Conecta una sola placa por el USB nativo (303A:1001).");
  return { port: ports[0].address, serial: ports[0].properties.serialNumber || "" };
}

function createPanel(build, cli, config) {
  const image = path.join(build, "lilyxm7.ino.bin");
  const compiled = fs.statSync(image).mtime.toLocaleString("es-MX");
  const token = randomBytes(32).toString("hex");
  const html = fs.readFileSync(path.join(root, "panel-lilyxm7.html"), "utf8")
    .replace("/* localToken */ null", JSON.stringify(token)).replace("<!-- build -->", compiled);
  const logPath = path.join(root, "logs", "panel_" + path.basename(build) + ".log");
  fs.mkdirSync(path.dirname(logPath), { recursive: true });
  const record = text => fs.appendFileSync(logPath, new Date().toISOString() + " " + text + "\n");
  async function detect() {
    const { stdout } = await promisify(execFile)(cli, [...config, "board", "list", "--discovery-timeout", "2s", "--json"],
      { windowsHide: true, timeout: 20000 });
    return selectBoard(JSON.parse(stdout.replace(/^\uFEFF/, "")));
  }
  let target, busy = false;
  return http.createServer(async (req, res) => {
    const host = "127.0.0.1:" + req.socket.localPort;
    res.setHeader("Cache-Control", "no-store");
    res.setHeader("X-Frame-Options", "DENY");
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("Content-Type", "text/plain; charset=utf-8");
    if (req.headers.host !== host) return res.writeHead(403).end();
    if (req.method === "GET" && req.url === "/") {
      res.setHeader("Content-Type", "text/html; charset=utf-8");
      return res.end(html);
    }
    if (req.method !== "POST" || req.headers.origin !== "http://" + host ||
        req.headers["x-lily"] !== token) return res.writeHead(403).end();
    if (req.url === "/usb-log") {
      let data = "";
      req.setEncoding("utf8");
      req.on("data", chunk => { if (data.length < 4096) data += chunk.slice(0, 4096 - data.length); });
      req.on("end", () => {
        try {
          record("USB " + JSON.stringify(data));
          res.writeHead(204).end();
        } catch { res.writeHead(500).end("No se pudo guardar el registro USB."); }
      });
      return;
    }
    if (busy) return res.writeHead(409).end("Hay una operación en curso.");
    busy = true;
    const send = entry => res.write(JSON.stringify(entry) + "\n");
    try {
      if (req.url === "/detect") {
        target = null;
        target = await detect();
        record("Detectada " + target.port);
        return res.end(target.port);
      }
      if (req.url !== "/upload" || !target) return res.writeHead(409).end("Primero detecta la placa.");
      const expected = target;
      target = null;
      const current = await detect();
      if (expected.port !== current.port || expected.serial !== current.serial)
        throw new Error("Cambió la placa. Repite la detección.");
      if (res.destroyed) return;
      const args = [...config, "upload", "--fqbn", "esp32:esp32:esp32s3", "--port", current.port,
        "--input-dir", build, "--verify", "--verbose", path.join(root, "lilyxm7")];
      const message = text => { record(text); send({ message: text }); };
      message("Grabando en " + current.port + ". El reinicio durante la carga es normal.");
      const child = spawn(cli, args, { windowsHide: true, stdio: ["ignore", "pipe", "pipe"] });
      for (const stream of [child.stdout, child.stderr]) {
        stream.setEncoding("utf8");
        let buffer = "";
        stream.on("data", chunk => {
          const lines = (buffer + chunk).split(/[\r\n]+/);
          buffer = lines.pop();
          for (const line of lines) if (line.trim()) message(line.trim());
        });
        stream.on("end", () => { if (buffer.trim()) message(buffer.trim()); });
      }
      const code = await new Promise((resolve, reject) => {
        child.once("error", reject);
        child.once("close", resolve);
      });
      if (code !== 0) throw new Error("Arduino CLI falló. Revisa la consola o " + logPath);
      record("Firmware verificado en " + current.port);
      send({ verified: true });
      res.end();
    } catch (error) {
      console.error(error.message);
      if (res.headersSent) {
        send({ error: error.message });
        res.end();
      } else res.writeHead(500).end(error.message);
    } finally { busy = false; }
  });
}

module.exports = { createPanel, selectBoard };
if (require.main === module) {
  const [build, cli, ...config] = process.argv.slice(2);
  const server = createPanel(build, cli, config);
  server.listen(0, "127.0.0.1", () => {
    const url = "http://127.0.0.1:" + server.address().port + "/";
    console.log("Panel LilyXM7   " + url);
    execFile("explorer.exe", [url], { windowsHide: true });
  });
}
