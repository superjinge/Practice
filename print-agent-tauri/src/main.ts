import { invoke } from "@tauri-apps/api/core";

const el = document.getElementById("port");
if (el) {
  invoke<number>("agent_port")
    .then((port) => {
      el.textContent = `本机服务: http://127.0.0.1:${port}`;
    })
    .catch(() => {
      el.textContent = "无法读取端口（仅桌面壳内可用）";
    });
}
