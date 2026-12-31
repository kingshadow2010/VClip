const api = {
  "1.21": "0.102.0",
  "1.21.1": "0.116.0",
  "1.21.2": "0.106.1",
  "1.21.3": "0.114.1",
  "1.21.4": "0.116.0",
  "1.21.5": "0.128.2",
  "1.21.6": "0.128.2",
  "1.21.7": "0.129.0",
  "1.21.8": "0.136.1",
  "1.21.9": "0.134.1",
  "1.21.10": "0.138.3",
  "1.21.11": "0.141.7",
  "26.1": "0.145.1",
  "26.2": "0.161.2",
  "26.3": "0.170.0",
  "26.4": "0.169.4"
};

function verify(mc, version, names, read, development = false) {
  function requireMatch(ok, label) {
    if (!ok) throw Error("Rejected " + mc + " JAR: " + label);
  }
  requireMatch(Object.hasOwn(api, mc), "unknown game target");
  requireMatch((development && version === "2.0.0-dev.1") || /^\d+\.\d+\.\d+$/.test(version), "expected a release version");
  const entries = new Set(names);
  requireMatch(entries.size === names.length, "duplicate ZIP entry");
  for (const path of names) {
    requireMatch(!/(^|\/)(Benchmark|FrameTrial|PackagedTrial|Startup|ReadbackTrial|SmokeShot|MatchedTrial|EditorTrial)(\$.*)?\.class$/.test(path), "test driver " + path);
    requireMatch(!/\.(exe|dll|dylib|so)$/i.test(path), "native binary in external-tools build");
  }
  const meta = JSON.parse(read("fabric.mod.json"));
  const mix = JSON.parse(read("vclip.mixins.json"));
  const java = mc.startsWith("26.") ? 25 : 21;
  requireMatch(meta.schemaVersion === 1 && meta.id === "vclip" && meta.version === version, "mod identity");
  requireMatch(meta.environment === "client", "environment");
  requireMatch(JSON.stringify(meta.entrypoints) === JSON.stringify({client:["dev.vclip.VClip"]}), "entrypoints");
  requireMatch(JSON.stringify(meta.mixins) === '["vclip.mixins.json"]', "mixin list");
  requireMatch(mix.required === true && mix.package === "dev.vclip.mixin" &&
    JSON.stringify(mix.client) === '["PresentMixin"]' && mix.injectors?.defaultRequire === 1, "capture mixin");
  const deps = {minecraft:mc, java:">="+java, fabricloader:">=0.20.1", "fabric-api":">="+api[mc]};
  for (const [key, value] of Object.entries(deps)) {
    requireMatch(meta.depends?.[key] === value, "dependency " + key);
  }
  const props = read("dev/vclip/build.properties").trim().split(/\r?\n/).sort();
  requireMatch(props.join("\n") === "minecraft="+mc+"\nversion="+version, "build properties");
  requireMatch(meta.icon === "assets/vclip/icon.png" && entries.has(meta.icon), "icon");
  for (const file of ["VClip", "ReplayEngine", "gui/Dashboard", "gui/Studio", "encoder/VideoSession", "mixin/PresentMixin"]) {
    const path = "dev/vclip/"+file+".class";
    requireMatch(entries.has(path), "missing "+path);
    const data = read(path, true);
    requireMatch(data.length >= 8 && data.readUInt32BE(0) === 0xcafebabe &&
      data.readUInt16BE(6) === java+44, "class version "+path);
  }
}

import {execFileSync} from "node:child_process";
import {resolve} from "node:path";
const [mc, version, jar] = process.argv.slice(2);
const file = resolve(jar);
const zip = (...args) => execFileSync("unzip", args, {maxBuffer: 16*1024*1024});
zip("-tqq", file);
const names = zip("-Z1", file).toString("utf8").trimEnd().split(/\r?\n/);
verify(mc, version, names, (name, binary) => {
  const data = zip("-p", file, name);
  return binary ? data : data.toString("utf8");
}, process.argv[5] === "--development");
console.log("JAR metadata OK", mc, version);
