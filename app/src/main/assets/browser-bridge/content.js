// Выполняется внутри страницы. Команды приходят от background.js.
browser.runtime.onMessage.addListener((cmd) => {
  try {
    if (cmd.op === "read") {
      const text = (document.body ? document.body.innerText : "").replace(/\n{3,}/g, "\n\n");
      return Promise.resolve({
        ok: true,
        url: location.href,
        title: document.title,
        text: text.slice(0, 20000),
      });
    }
    const el = document.querySelector(cmd.selector || "");
    if (!el) {
      return Promise.resolve({ ok: false, error: "Элемент не найден: " + cmd.selector });
    }
    if (cmd.op === "click") {
      el.click();
      return Promise.resolve({ ok: true, data: "Нажато: " + cmd.selector });
    }
    if (cmd.op === "type") {
      el.focus();
      el.value = cmd.text;
      el.dispatchEvent(new Event("input", { bubbles: true }));
      el.dispatchEvent(new Event("change", { bubbles: true }));
      return Promise.resolve({ ok: true, data: "Введено в " + cmd.selector });
    }
    return Promise.resolve({ ok: false, error: "Неизвестная команда: " + cmd.op });
  } catch (e) {
    return Promise.resolve({ ok: false, error: String(e) });
  }
});
