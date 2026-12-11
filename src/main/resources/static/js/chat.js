import "./fullscreen.js";
import SockJS from "https://cdn.jsdelivr.net/npm/sockjs-client@1.6.1/+esm";
import { Client } from "https://cdn.jsdelivr.net/npm/@stomp/stompjs@7.1.1/esm6/index.js";

const root = document.querySelector("#chat-app");
if (root) {
    const roomId = root.dataset.roomId;
    const userId = root.dataset.userId;
    const languageA = root.dataset.languageA;
    const languageB = root.dataset.languageB;
    const messages = document.querySelector("#chat-messages");
    const errorBox = document.querySelector("#chat-error");
    const connectionStatuses = document.querySelectorAll("[data-chat-connection-status]");
    const translationStatus = document.querySelector("#translation-status");
    const typingIndicator = document.querySelector("#typing-indicator");
    const sourceLanguage = document.querySelector("#source-language");
    const targetLanguage = document.querySelector("#preferred-language");
    const input = document.querySelector("#chat-content");
    const translationCache = new Map();
    let translationGeneration = 0;
    let localTyping = false;
    let typingTimer;
    let remoteTypingTimer;

    function showChatStatus(message, isError = false) {
        errorBox.textContent = message;
        errorBox.classList.toggle("hidden", !message);
        errorBox.classList.toggle("text-rose-600", isError);
        errorBox.classList.toggle("text-slate-500", !isError);
    }

    function setConnectionStatus(connected) {
        connectionStatuses.forEach(connectionStatus => {
            connectionStatus.classList.remove("status-completed", "status-pending");
            connectionStatus.classList.add(connected ? "status-completed" : "status-pending");
            connectionStatus.replaceChildren();
            const dot = document.createElement("span");
            dot.className = "h-1.5 w-1.5 rounded-full bg-current";
            connectionStatus.append(dot, document.createTextNode(connected ? "Connected" : "Reconnecting…"));
        });
    }

    function publishTyping(typing) {
        if (!stomp.connected) return;
        stomp.publish({
            destination: `/app/rooms/${roomId}/typing`,
            body: JSON.stringify({ typing })
        });
    }

    function receiveTyping(update) {
        if (update.senderId === userId) return;
        window.clearTimeout(remoteTypingTimer);
        typingIndicator.textContent = update.typing ? `${update.senderName} is typing…` : "";
        typingIndicator.classList.toggle("hidden", !update.typing);
        if (update.typing) {
            remoteTypingTimer = window.setTimeout(() => {
                typingIndicator.textContent = "";
                typingIndicator.classList.add("hidden");
            }, 2500);
        }
    }

    function stopTyping() {
        window.clearTimeout(typingTimer);
        if (!localTyping) return;
        localTyping = false;
        publishTyping(false);
    }

    function normalizeLanguage(language) {
        return (language || "").replaceAll("_", "-").toLowerCase();
    }

    function translationKey(messageId, language) {
        return `${messageId}:${normalizeLanguage(language)}`;
    }

    function addTranslation(article, language, text) {
        const container = article.querySelector("[data-translations]");
        const normalizedLanguage = normalizeLanguage(language);
        let entry = [...container.querySelectorAll("[data-translation-entry]")]
            .find(item => normalizeLanguage(item.dataset.language) === normalizedLanguage);
        if (!entry) {
            entry = document.createElement("div");
            entry.dataset.translationEntry = "";
            entry.dataset.language = language;
            entry.hidden = true;
            const translatedText = document.createElement("span");
            translatedText.dataset.translationText = "";
            entry.append(translatedText);
            container.append(entry);
        }
        entry.querySelector("[data-translation-text]").textContent = text;
        translationCache.set(translationKey(article.dataset.messageId, language), text);
    }

    function createMessage(message) {
        const article = document.createElement("article");
        article.dataset.message = "";
        article.dataset.messageId = message.id;
        article.dataset.senderId = message.senderId;
        article.dataset.sourceLanguage = message.originalLanguage || "auto";
        article.className = `flex py-2.5 ${message.senderId === userId ? "justify-end" : "justify-start"}`;

        const bubble = document.createElement("div");
        bubble.className = `message-bubble w-fit max-w-[94%] rounded-2xl border px-3.5 py-3 shadow-sm sm:max-w-[82%] ${
            message.senderId === userId ? "border-indigo-100 bg-indigo-50/80" : "border-slate-200 bg-white"
        }`;

        const header = document.createElement("div");
        header.className = "flex items-center gap-2";
        const sender = document.createElement("strong");
        sender.className = "max-w-40 truncate text-xs font-semibold text-slate-700";
        sender.textContent = message.senderId === userId ? "You" : message.senderName;
        const time = document.createElement("time");
        time.className = "ml-auto shrink-0 text-[11px] text-slate-400";
        time.dateTime = message.sentAt;
        time.textContent = new Date(message.sentAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
        header.append(sender, time);

        const original = document.createElement("p");
        original.dataset.originalText = "";
        original.className = "hidden";
        original.textContent = message.content;
        const translations = document.createElement("div");
        translations.dataset.translations = "";
        translations.className = "hidden";

        const tiers = document.createElement("div");
        tiers.className = "message-language-tiers mt-2.5";
        for (const [name, secondary] of [["primary", false], ["secondary", true]]) {
            const tier = document.createElement("div");
            tier.dataset.viewTier = name;
            tier.className = `message-language-tier ${secondary ? "translation-display mt-2.5 border-t border-slate-200/80 pt-2.5" : ""}`;
            const tierHeader = document.createElement("div");
            tierHeader.className = "flex items-center gap-2";
            const badge = document.createElement("span");
            badge.dataset.viewLanguage = "";
            badge.className = `language-badge ${secondary ? "language-badge-target" : ""}`;
            const state = document.createElement("span");
            state.dataset.viewStatus = "";
            state.className = "translation-status";
            const copy = document.createElement("button");
            copy.type = "button";
            copy.className = "icon-button copy-view-text ml-auto !h-7 !w-7";
            copy.setAttribute("aria-label", "Copy message text");
            copy.title = "Copy message text";
            const icon = document.createElement("i");
            icon.dataset.lucide = "copy";
            icon.className = "h-3.5 w-3.5";
            copy.append(icon);
            tierHeader.append(badge, state, copy);
            const text = document.createElement("p");
            text.dataset.viewText = "";
            text.className = secondary
                ? "message-content mt-1.5 whitespace-pre-wrap text-sm leading-6 text-indigo-950"
                : "message-content mt-1.5 text-[15px] font-medium leading-6 text-slate-800";
            tier.append(tierHeader, text);
            tiers.append(tier);
        }
        bubble.append(header, original, translations, tiers);
        article.append(bubble);
        Object.entries(message.translations || {}).forEach(([language, text]) => addTranslation(article, language, text));
        return article;
    }

    function cachedTranslation(article, language) {
        const key = translationKey(article.dataset.messageId, language);
        if (translationCache.has(key)) return translationCache.get(key);
        const entry = [...article.querySelectorAll("[data-translation-entry]")]
            .find(item => normalizeLanguage(item.dataset.language) === normalizeLanguage(language));
        if (!entry) return undefined;
        const text = entry.querySelector("[data-translation-text]")?.textContent;
        if (text !== undefined) translationCache.set(key, text);
        return text;
    }

    async function renderLanguageTier(article, language, tierName, generation) {
        const originalLanguage = normalizeLanguage(article.dataset.sourceLanguage);
        const target = normalizeLanguage(language);
        const tier = article.querySelector(`[data-view-tier="${tierName}"]`);
        const badge = tier.querySelector("[data-view-language]");
        const status = tier.querySelector("[data-view-status]");
        const text = tier.querySelector("[data-view-text]");
        const originalText = article.querySelector("[data-original-text]").textContent;
        badge.textContent = target.toUpperCase();

        if (originalLanguage === target) {
            status.textContent = "Original";
            text.textContent = originalText;
            return true;
        }

        const cached = cachedTranslation(article, target);
        if (cached !== undefined) {
            status.textContent = "Translated";
            text.textContent = cached;
            return true;
        }

        status.textContent = "Translating…";
        text.textContent = "Translating…";
        try {
            const response = await window.apiRequest("/api/text-translations", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    text: originalText,
                    sourceLanguage: originalLanguage || "auto",
                    targetLanguage: target
                })
            });
            if (!response.ok) throw new Error(await window.readProblem(response));
            const result = await response.json();
            if (generation !== translationGeneration) return false;
            addTranslation(article, target, result.translatedText);
            status.textContent = "Translated";
            text.textContent = result.translatedText;
            return true;
        } catch (error) {
            if (generation !== translationGeneration) return false;
            status.textContent = "Unavailable";
            text.textContent = "Translation could not be loaded.";
            showChatStatus(error.message || "Could not translate this message.", true);
            return false;
        }
    }

    async function renderMessageLanguages(article, own, partner, generation) {
        const results = await Promise.all([
            renderLanguageTier(article, own, "primary", generation),
            renderLanguageTier(article, partner, "secondary", generation)
        ]);
        return results.every(Boolean);
    }

    function updateParticipantLanguages(own, partner) {
        document.querySelectorAll("[data-participant-id]").forEach(participant => {
            const language = participant.dataset.participantId === userId ? own : partner;
            participant.dataset.language = language;
            const badge = participant.querySelector(".language-badge");
            if (badge) badge.textContent = language.toUpperCase();
        });
    }

    async function refreshTranslations() {
        const generation = ++translationGeneration;
        const own = sourceLanguage.value;
        const partner = targetLanguage.value;
        const items = [...messages.querySelectorAll("[data-message]")];
        translationStatus.textContent = `Updating both room languages: ${own.toUpperCase()} and ${partner.toUpperCase()}.`;
        let next = 0;
        let failed = false;
        const workers = Array.from({ length: Math.min(3, items.length) }, async () => {
            while (next < items.length && generation === translationGeneration) {
                const article = items[next++];
                if (!await renderMessageLanguages(article, own, partner, generation)) failed = true;
            }
        });
        await Promise.all(workers);
        if (generation === translationGeneration) {
            translationStatus.textContent = failed
                ? "Some room translations could not be loaded."
                : `Room translations shown in ${own.toUpperCase()} and ${partner.toUpperCase()}.`;
        }
    }

    function appendMessage(message) {
        if (messages.querySelector(`[data-message-id="${CSS.escape(message.id)}"]`)) return;
        const wasNearBottom = messages.scrollHeight - messages.clientHeight - messages.scrollTop < 80;
        document.querySelector("#empty-chat")?.remove();
        const article = createMessage(message);
        messages.append(article);
        window.lucide?.createIcons({ root: article });
        void renderMessageLanguages(article, sourceLanguage.value, targetLanguage.value, translationGeneration);
        if (wasNearBottom) messages.scrollTop = messages.scrollHeight;
        if (message.senderId === userId) showChatStatus("");
    }

    messages.addEventListener("click", async event => {
        const button = event.target.closest(".copy-view-text");
        if (!button) return;
        const text = button.closest("[data-view-tier]")?.querySelector("[data-view-text]")?.textContent;
        if (!text) return;
        try {
            await navigator.clipboard.writeText(text);
            window.showToast("Message text copied");
        } catch {
            showChatStatus("Clipboard access is unavailable.", true);
        }
    });

    document.querySelector("#copy-room-id").addEventListener("click", async event => {
        try {
            await navigator.clipboard.writeText(event.currentTarget.dataset.copyId);
            window.showToast("Room ID copied");
        } catch {
            showChatStatus("Clipboard access is unavailable.", true);
        }
    });

    document.addEventListener("lingua:fullscreen-error", event => {
        if (["conversation-panel", "room-sidebar"].includes(event.detail.targetId)) {
            showChatStatus(event.detail.message, true);
        }
    });

    const stomp = new Client({
        webSocketFactory: () => new SockJS("/ws"),
        reconnectDelay: 3000,
        onConnect: () => {
            setConnectionStatus(true);
            // Room topic carries persisted chat payloads and short-lived typing updates.
            stomp.subscribe(`/topic/rooms/${roomId}`, frame => {
                const message = JSON.parse(frame.body);
                if (message.type === "typing") {
                    receiveTyping(message);
                    return;
                }
                appendMessage(message);
            });
        },
        onWebSocketClose: () => {
            setConnectionStatus(false);
            typingIndicator.classList.add("hidden");
        },
        onStompError: frame => showChatStatus(frame.headers.message || "Chat connection failed.", true)
    });
    stomp.activate();

    // Room navigation awaits this hook so the STOMP session closes before leaving.
    window.linguaChat = {
        deactivate: async () => {
            stopTyping();
            window.clearTimeout(remoteTypingTimer);
            translationGeneration++;
            await stomp.deactivate();
        }
    };

    document.querySelector("#chat-form").addEventListener("submit", event => {
        event.preventDefault();
        const content = input.value.trim();
        if (!content) {
            showChatStatus("Enter a message.", true);
            return;
        }
        if (!stomp.connected) {
            showChatStatus("Chat is reconnecting. Try again when it is connected.", true);
            return;
        }
        try {
            stomp.publish({
                destination: `/app/rooms/${roomId}/send`,
                body: JSON.stringify({
                    content,
                    sourceLanguage: sourceLanguage.value,
                    targetLanguage: targetLanguage.value,
                    translateForRecipients: true
                })
            });
            stopTyping();
            input.value = "";
            input.style.height = "auto";
            showChatStatus("");
        } catch (error) {
            showChatStatus(error.message || "Could not send this message.", true);
        }
    });

    input.addEventListener("keydown", event => {
        if (event.key === "Enter" && !event.shiftKey && !event.isComposing) {
            event.preventDefault();
            document.querySelector("#chat-form").requestSubmit();
        }
    });

    input.addEventListener("input", () => {
        input.style.height = "auto";
        input.style.height = `${Math.min(input.scrollHeight, 144)}px`;
        if (input.value.trim() && !localTyping) {
            localTyping = true;
            publishTyping(true);
        } else if (!input.value.trim()) {
            stopTyping();
        }
        window.clearTimeout(typingTimer);
        if (localTyping) typingTimer = window.setTimeout(stopTyping, 1200);
    });
    input.addEventListener("blur", stopTyping);

    function updateRoomLanguagePair(changedSelect) {
        if (changedSelect === sourceLanguage) {
            targetLanguage.value = sourceLanguage.value === languageA ? languageB : languageA;
        } else {
            sourceLanguage.value = targetLanguage.value === languageA ? languageB : languageA;
        }
        updateParticipantLanguages(sourceLanguage.value, targetLanguage.value);
        void refreshTranslations();
    }

    sourceLanguage.addEventListener("change", () => updateRoomLanguagePair(sourceLanguage));
    targetLanguage.addEventListener("change", () => updateRoomLanguagePair(targetLanguage));
    document.querySelector("#swap-languages").addEventListener("click", () => {
        const previousSource = sourceLanguage.value;
        sourceLanguage.value = targetLanguage.value;
        targetLanguage.value = previousSource;
        updateParticipantLanguages(sourceLanguage.value, targetLanguage.value);
        void refreshTranslations();
    });

    document.querySelector("#leave-room").addEventListener("click", async event => {
        const button = event.currentTarget;
        button.disabled = true;
        showChatStatus("");
        try {
            const response = await window.apiRequest(`/api/rooms/${encodeURIComponent(roomId)}/leave`, {
                method: "POST"
            });
            if (!response.ok) throw new Error(await window.readProblem(response));

            const cleanupErrors = [];
            for (const cleanup of [window.linguaCall?.disconnect, window.linguaChat?.deactivate]) {
                if (!cleanup) continue;
                try {
                    await cleanup();
                } catch (error) {
                    cleanupErrors.push(error);
                }
            }
            if (cleanupErrors.length) {
                const details = cleanupErrors.map(error => error.message).filter(Boolean).join("; ");
                showChatStatus(`Left the room, but cleanup reported: ${details || "an unknown error"}`, true);
                window.setTimeout(() => window.location.assign("/rooms"), 1200);
                return;
            }
            window.location.assign("/rooms");
        } catch (error) {
            showChatStatus(error.message || "Could not leave this room.", true);
            button.disabled = false;
        }
    });

    updateParticipantLanguages(sourceLanguage.value, targetLanguage.value);
    void refreshTranslations();
}
