// Соединение с приложением Varkula (нативный порт с именем "varkula").
const port = browser.runtime.connectNative("varkula");

port.onMessage.addListener(async (cmd) => {
  let reply;
  try {
    const tabs = await browser.tabs.query({ active: true });
    const tab = tabs[0];
    if (!tab) throw new Error("Нет активной страницы");
    reply = await browser.tabs.sendMessage(tab.id, cmd);
  } catch (e) {
    reply = { ok: false, error: String(e) };
  }
  port.postMessage(Object.assign({}, reply, { id: cmd.id }));
});
