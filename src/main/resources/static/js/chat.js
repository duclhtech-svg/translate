import SockJS from "https://cdn.jsdelivr.net/npm/sockjs-client@1.6.1/+esm";
import { Client } from "https://cdn.jsdelivr.net/npm/@stomp/stompjs@7.1.1/esm6/index.js";

const root = document.querySelector("#chat-app");
if (root) {
    const roomId = root.dataset.roomId;
    const userId = root.dataset.userId;
    const userName = root.dataset.userName;
    const messages = document.querySelector("#chat-messages");
    const errorBox = document.querySelector("#chat-error");
    const showChatStatus = message => {
        errorBox.textContent = message;
        errorBox.classList.toggle("text-rose-600", Boolean(message) && !message.endsWith("."));
    };
    let connectionNumber = 0;
    const syncRecentMessages = async currentConnection => {
        try {
            const response = await window.apiRequest(`/api/rooms/${encodeURIComponent(roomId)}/messages`);
            if (!response.ok) throw new Error(await window.readProblem(response));
            const history = await response.json();
            history.forEach(message => {
                if (!messages.querySelector(`[data-message-id="${CSS.escape(message.id)}"]`)) appendMessage(message);
            });
            if (stomp.connected && currentConnection === connectionNumber) showChatStatus("Chat connected.");
        } catch (exception) {
            if (stomp.connected && currentConnection === connectionNumber) {
                showChatStatus(`Chat connected, but message sync failed: ${exception.message}`);
            }
        }
    };
    const stomp = new Client({
        webSocketFactory: () => new SockJS("/ws"),
        reconnectDelay: 3000,
        onConnect: async () => {
            const currentConnection = ++connectionNumber;
            stomp.subscribe(`/topic/rooms/${roomId}`, frame => {
                const message = JSON.parse(frame.body);
                if (!messages.querySelector(`[data-message-id="${CSS.escape(message.id)}"]`)) appendMessage(message);
            });
            showChatStatus("Chat connected. Syncing recent messages…");
            await syncRecentMessages(currentConnection);
        },
        onWebSocketClose: () => showChatStatus("Chat disconnected. Reconnecting…"),
        onStompError: frame => showChatStatus(frame.headers.message || "Chat connection failed.")
    });
    messages.scrollTop = messages.scrollHeight;
    stomp.activate();

    function appendMessage(message) {
        document.querySelector("#empty-chat")?.remove();
        const article = document.createElement("article");
        article.className = "message";
        article.dataset.messageId = message.id;
        const header = document.createElement("div");
        header.className = "flex items-baseline justify-between gap-3";
        const sender = document.createElement("strong");
        sender.className = "truncate text-sm font-semibold text-slate-800";
        sender.textContent = message.senderName;
        const time = document.createElement("time");
        time.className = "shrink-0 text-xs text-slate-400";
        time.textContent = new Date(message.sentAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
        header.append(sender, time);
        const content = document.createElement("div");
        content.className = "message-content mt-1.5 text-sm leading-6 text-slate-600";
        content.textContent = message.content;
        article.append(header, content);
        Object.entries(message.translations || {}).forEach(([language, text]) => {
            const translation = document.createElement("div");
            translation.className = "mt-2 rounded-lg bg-indigo-50/70 px-3 py-2 text-sm text-indigo-800";
            const languageLabel = document.createElement("span");
            languageLabel.className = "mr-1 text-xs font-semibold uppercase";
            languageLabel.textContent = language;
            const translatedText = document.createElement("span");
            translatedText.textContent = text;
            translation.append(languageLabel, translatedText);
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
            showChatStatus(stomp.connected ? "Enter a message." : "Connecting to chat…");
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
        showChatStatus("");
    });

    document.querySelector("#preferred-language").addEventListener("change", async event => {
        const language = event.currentTarget.value.trim();
        const response = await window.apiRequest("/api/users/me/language", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ language })
        });
        if (!response.ok) {
            showChatStatus(await window.readProblem(response));
            return;
        }
        showChatStatus("Language preference saved.");
    });
}
