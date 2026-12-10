import SockJS from "https://cdn.jsdelivr.net/npm/sockjs-client@1.6.1/+esm";
import { Client } from "https://cdn.jsdelivr.net/npm/@stomp/stompjs@7.1.1/esm6/index.js";

const root = document.querySelector("#chat-app");
if (root) {
    const roomId = root.dataset.roomId;
    const userId = root.dataset.userId;
    const userName = root.dataset.userName;
    const messages = document.querySelector("#chat-messages");
    const errorBox = document.querySelector("#chat-error");
    const stomp = new Client({
        webSocketFactory: () => new SockJS("/ws"),
        reconnectDelay: 3000,
        onConnect: () => stomp.subscribe(`/topic/rooms/${roomId}`, frame => {
            const message = JSON.parse(frame.body);
            if (!messages.querySelector(`[data-message-id="${CSS.escape(message.id)}"]`)) appendMessage(message);
        }),
        onStompError: frame => { errorBox.textContent = frame.headers.message || "Chat connection failed."; }
    });
    stomp.activate();

    function appendMessage(message) {
        document.querySelector("#empty-chat")?.remove();
        const article = document.createElement("article");
        article.className = "message";
        article.dataset.messageId = message.id;
        const header = document.createElement("div");
        const sender = document.createElement("strong");
        sender.textContent = message.senderName;
        const time = document.createElement("span");
        time.className = "text-secondary small ms-2";
        time.textContent = new Date(message.sentAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
        header.append(sender, time);
        const content = document.createElement("div");
        content.className = "message-content";
        content.textContent = message.content;
        article.append(header, content);
        Object.entries(message.translations || {}).forEach(([language, text]) => {
            const translation = document.createElement("div");
            translation.className = "small text-primary";
            translation.textContent = `${language}: ${text}`;
            article.append(translation);
        });
        messages.append(article);
        messages.scrollTop = messages.scrollHeight;
    }

    document.querySelector("#chat-form").addEventListener("submit", event => {
        event.preventDefault();
        const input = document.querySelector("#chat-content");
        const content = input.value.trim();
        if (!content || !stomp.connected) {
            errorBox.textContent = stomp.connected ? "Enter a message." : "Connecting to chat...";
            return;
        }
        stomp.publish({
            destination: `/app/rooms/${roomId}/send`,
            body: JSON.stringify({
                content,
                translateForRecipients: document.querySelector("#translate-message").checked
            })
        });
        input.value = "";
        errorBox.textContent = "";
    });

    document.querySelector("#preferred-language").addEventListener("change", async event => {
        const language = event.currentTarget.value.trim();
        const response = await window.apiRequest("/api/users/me/language", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ language })
        });
        if (!response.ok) {
            errorBox.textContent = await window.readProblem(response);
            return;
        }
        errorBox.textContent = "Language preference saved.";
    });
}
