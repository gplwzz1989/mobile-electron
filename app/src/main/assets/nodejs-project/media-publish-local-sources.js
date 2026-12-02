var __create = Object.create;
var __defProp = Object.defineProperty;
var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
var __getOwnPropNames = Object.getOwnPropertyNames;
var __getProtoOf = Object.getPrototypeOf;
var __hasOwnProp = Object.prototype.hasOwnProperty;
var __export = (target, all) => {
  for (var name in all)
    __defProp(target, name, { get: all[name], enumerable: true });
};
var __copyProps = (to, from, except, desc) => {
  if (from && typeof from === "object" || typeof from === "function") {
    for (let key of __getOwnPropNames(from))
      if (!__hasOwnProp.call(to, key) && key !== except)
        __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
  }
  return to;
};
var __toESM = (mod, isNodeMode, target) => (target = mod != null ? __create(__getProtoOf(mod)) : {}, __copyProps(
  // If the importer is in node compatibility mode or this is not an ESM
  // file that has been converted to a CommonJS file using a Babel-
  // compatible transform (i.e. "__esModule" has not been set), then set
  // "default" to the CommonJS "module.exports" for node compatibility.
  isNodeMode || !mod || !mod.__esModule ? __defProp(target, "default", { value: mod, enumerable: true }) : target,
  mod
));
var __toCommonJS = (mod) => __copyProps(__defProp({}, "__esModule", { value: true }), mod);

// src/media-publish/local-sources.ts
var local_sources_exports = {};
__export(local_sources_exports, {
  LocalPublishSources: () => LocalPublishSources
});
module.exports = __toCommonJS(local_sources_exports);
var fs = __toESM(require("node:fs"));
var LocalPublishSources = class {
  allowed = /* @__PURE__ */ new Set();
  allow(paths) {
    for (const value of paths) this.allowed.add(fs.realpathSync(value));
  }
  valid(value) {
    if (typeof value !== "string") return false;
    try {
      return this.allowed.has(fs.realpathSync(value)) && fs.statSync(value).isFile();
    } catch {
      return false;
    }
  }
  validArticle(html) {
    if (typeof html !== "string") return false;
    for (const match of html.matchAll(/\b(?:src|data-src)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/gi)) {
      const raw = (match[1] ?? match[2] ?? match[3] ?? "").replace(/&amp;/g, "&");
      if (!raw || /^(?:https?:|data:|\/\/)/i.test(raw)) continue;
      let path = raw;
      if (raw.startsWith("local-media:")) {
        try {
          const url = new URL(raw);
          path = url.searchParams.get("path") || decodeURIComponent(url.pathname);
        } catch {
          return false;
        }
      }
      if (!this.valid(path)) return false;
    }
    return true;
  }
};
// Annotate the CommonJS export names for ESM import in node:
0 && (module.exports = {
  LocalPublishSources
});
