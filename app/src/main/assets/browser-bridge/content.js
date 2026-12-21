// Выполняется внутри страницы. Открывает нативный порт в приложение Varkula
// и выполняет команды агента прямо в текущем документе. Сообщения идут по
// одному порту в обе стороны — без browser.tabs, который для страниц,
// созданных приложением, не работает.
const port = browser.runtime.connectNative("varkula");

port.onMessage.addListener((cmd) => {
  let reply;
  try {
    if (cmd.op === "read") {
      const text = (document.body ? document.body.innerText : "").replace(/\n{3,}/g, "\n\n");
      reply = {
        ok: true,
        url: location.href,
        title: document.title,
        text: text.slice(0, 20000),
      };
    } else {
      const el = document.querySelector(cmd.selector || "");
      if (!el) {
        reply = { ok: false, error: "Элемент не найден: " + cmd.selector };
      } else if (cmd.op === "click") {
        el.click();
        reply = { ok: true, data: "Нажато: " + cmd.selector };
      } else if (cmd.op === "type") {
        el.focus();
        el.value = cmd.text;
        el.dispatchEvent(new Event("input", { bubbles: true }));
        el.dispatchEvent(new Event("change", { bubbles: true }));
        reply = { ok: true, data: "Введено в " + cmd.selector };
      } else {
        reply = { ok: false, error: "Неизвестная команда: " + cmd.op };
      }
    }
  } catch (e) {
    reply = { ok: false, error: String(e) };
  }
  port.postMessage(Object.assign({}, reply, { id: cmd.id }));
});
