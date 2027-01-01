"use strict";

const port = browser.runtime.connectNative("arionPageTools");

port.onMessage.addListener((message) => {
  if (message.action === "zoom" && Number.isFinite(message.percent)) {
    const percent = Math.min(200, Math.max(50, message.percent));
    document.documentElement.style.zoom = percent === 100 ? "" : percent / 100;
  } else if (message.action === "read") {
    const content = document.querySelector("article, main, [role=main]") || document.body;
    port.postMessage({ id: message.id, text: content?.innerText?.slice(0, 120000) || "" });
  }
});
