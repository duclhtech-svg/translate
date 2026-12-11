import { closeFullscreen } from "./fullscreen.js";
import {
    addTerminalPunctuation,
    collectSpeechInterim,
    getCumulativeSpeechRemainder,
    normalizeAfterCommas,
    splitSpeechChunk
} from "./speech-transcription.js";
import { Room, RoomEvent, Track } from "https://cdn.jsdelivr.net/npm/livekit-client@2.9.0/dist/livekit-client.esm.mjs";

const app = document.querySelector("#chat-app");
if (app) {
    let room;
    const grid = document.querySelector("#video-grid");
    const error = document.querySelector("#call-error");
    const joinButton = document.querySelector("#join-video");
    const leaveButton = document.querySelector("#leave-video");
    const controls = document.querySelector("#call-controls");
    const microphoneButton = document.querySelector("#toggle-microphone");
    const cameraButton = document.querySelector("#toggle-camera");
    const screenShareButton = document.querySelector("#toggle-screen-share");
    const speechButton = document.querySelector("#translate-speech");
    const systemAudioButton = document.querySelector("#translate-system-audio");
    const sourceLanguage = document.querySelector("#source-language");
    const targetLanguage = document.querySelector("#preferred-language");
    const settingsButton = document.querySelector("#room-settings-button");
    const settingsDialog = document.querySelector("#room-settings");
    const geminiToggle = document.querySelector("#gemini-stt-toggle");
    const geminiSettingsStatus = document.querySelector("#gemini-settings-status");
    const speechRecognitionNote = document.querySelector("#speech-recognition-note");
    const geminiConfigured = app.dataset.geminiSttConfigured === "true";
    let microphoneEnabled = false;
    let cameraEnabled = false;
    let screenShareEnabled = false;
    let screenShareTileId = 0;
    let transcription;
    let systemAudioCapture;
    let geminiSttEnabled = false;

    settingsButton.addEventListener("click", () => settingsDialog.showModal());
    settingsDialog.addEventListener("click", event => {
        if (event.target === settingsDialog) settingsDialog.close();
    });
    geminiToggle.addEventListener("change", () => {
        if (transcription?.active) {
            geminiToggle.checked = geminiSttEnabled;
            showCallMessage("Stop the current transcription before changing its speech engine.");
            return;
        }
        geminiSttEnabled = geminiConfigured && geminiToggle.checked;
        if (speechRecognitionNote) {
            speechRecognitionNote.textContent = geminiSttEnabled
                ? "Gemini Smart transcription sends selected microphone or system audio to Google for live transcription."
                : "Speech recognition is provided by your browser and may use its online speech service.";
        }
        if (geminiSettingsStatus) {
            geminiSettingsStatus.textContent = geminiSttEnabled
                ? "Gemini is enabled for the next microphone or system-audio transcription."
                : "Gemini is disabled. Browser speech recognition will be used.";
            geminiSettingsStatus.classList.remove("hidden");
        }
    });

    function reportTranscription(session, error) {
        document.dispatchEvent(new CustomEvent("lingua:speech-transcription", {
            detail: {
                active: Boolean(session?.active),
                source: `${session?.useGemini ? "Gemini · " : ""}${session?.kind === "system" ? "System audio" : "Microphone"}`,
                text: session?.geminiConnecting
                    ? "Connecting to Gemini…"
                    : session ? (session.useGemini
                    ? appendSpeechText(session.pendingText, session.interimText)
                    : normalizeAfterCommas(appendSpeechText(session.pendingText, session.interimText), session.language)) : "",
                error
            }
        }));
    }

    function updateTranscriptionButtons() {
        speechButton.classList.toggle("hidden", !room || !microphoneEnabled);
        const microphoneActive = transcription?.kind === "microphone";
        speechButton.setAttribute("aria-pressed", String(microphoneActive));
        speechButton.innerHTML = microphoneActive
            ? '<i data-lucide="mic-off" class="h-4 w-4"></i><span class="hidden sm:inline">Stop translation</span>'
            : '<i data-lucide="mic" class="h-4 w-4"></i><span class="hidden sm:inline">Translate speech</span>';
        const systemActive = transcription?.kind === "system";
        systemAudioButton.classList.toggle("hidden", !room);
        systemAudioButton.setAttribute("aria-pressed", String(systemActive));
        systemAudioButton.innerHTML = systemActive
            ? '<i data-lucide="square" class="h-4 w-4"></i><span class="hidden sm:inline">Stop system audio</span>'
            : '<i data-lucide="audio-lines" class="h-4 w-4"></i><span class="hidden sm:inline">Translate system audio</span>';
        window.lucide?.createIcons();
    }

    function speechRecognitionConstructor() {
        return window.SpeechRecognition || window.webkitSpeechRecognition;
    }

    function sendSpeechText(session, text) {
        if (!text.trim()) return true;
        const content = session.useGemini ? text.trim() : normalizeAfterCommas(text.trim(), session.language);
        const sent = window.linguaChat?.sendTranscript(content, session.language, session.targetLanguage);
        if (!sent) {
            reportTranscription(session, "Chat is reconnecting. The recognized text is still waiting to send.");
            return false;
        }
        return true;
    }

    function sendReadySpeechChunks(session, flush = false) {
        let text = session.pendingText;
        let split;
        while ((split = splitSpeechChunk(text))) {
            const chunk = addTerminalPunctuation(split.chunk, session.language, "comma");
            session.pendingText = text;
            if (!sendSpeechText(session, chunk)) {
                return;
            }
            if (session.useGemini) session.geminiSentLength += split.consumed;
            text = split.remainder;
        }
        if (flush && text.trim()) {
            session.pendingText = text;
            if (sendSpeechText(session, addTerminalPunctuation(text, session.language, "period"))) {
                if (session.useGemini) session.geminiSentLength += text.length;
                text = "";
            }
        }
        session.pendingText = text;
        reportTranscription(session);
    }

    function sendReadyGeminiInterimChunks(session) {
        let text = session.interimText;
        let split;
        while ((split = splitSpeechChunk(text))) {
            const chunk = addTerminalPunctuation(split.chunk, session.language, "comma");
            session.interimText = text;
            if (!sendSpeechText(session, chunk)) break;
            session.geminiInterimSentLength += split.consumed;
            text = split.remainder;
        }
        session.interimText = text;
    }

    function appendSpeechText(existing, addition) {
        const left = existing.trimEnd();
        const right = addition.trim();
        if (!left) return right;
        if (!right) return left;
        return `${left}${/^[,.，。!?！？;；]/.test(right) ? "" : " "}${right}`;
    }

    function commonPrefixLength(left, right) {
        let length = 0;
        while (length < left.length && length < right.length && left[length] === right[length]) length++;
        return length;
    }

    function encodePcm16Base64(samples, sampleRate) {
        const ratio = sampleRate / 16000;
        const length = Math.floor(samples.length / ratio);
        const buffer = new ArrayBuffer(length * 2);
        const view = new DataView(buffer);
        for (let index = 0; index < length; index++) {
            const position = index * ratio;
            const lower = Math.floor(position);
            const fraction = position - lower;
            const first = samples[lower] || 0;
            const second = samples[Math.min(lower + 1, samples.length - 1)] || 0;
            const sample = Math.max(-1, Math.min(1, first + (second - first) * fraction));
            view.setInt16(index * 2, sample < 0 ? sample * 0x8000 : sample * 0x7fff, true);
        }
        const bytes = new Uint8Array(buffer);
        let binary = "";
        for (let index = 0; index < bytes.length; index += 8192) {
            binary += String.fromCharCode(...bytes.subarray(index, index + 8192));
        }
        return btoa(binary);
    }

    async function startGeminiAudioCapture(session) {
        try {
            await window.linguaChat.startGeminiTranscription();
            if (!session.active) {
                window.linguaChat.stopGeminiTranscription();
                return;
            }
            const AudioContextConstructor = window.AudioContext || window.webkitAudioContext;
            if (!AudioContextConstructor) throw new Error("Audio capture is not supported in this browser.");
            const stream = session.track ? new MediaStream([session.track]) : session.stream;
            if (!stream?.getAudioTracks().length) throw new Error("No audio track is available for transcription.");

            const context = new AudioContextConstructor({ sampleRate: 16000 });
            session.audioContext = context;
            await context.resume();
            if (!session.active) return;
            const source = context.createMediaStreamSource(stream);
            const processor = context.createScriptProcessor(2048, 1, 1);
            const mutedOutput = context.createGain();
            mutedOutput.gain.value = 0;
            session.audioProcessor = processor;
            session.audioSource = source;
            session.mutedOutput = mutedOutput;
            processor.onaudioprocess = event => {
                if (!session.active) return;
                const audio = encodePcm16Base64(
                    event.inputBuffer.getChannelData(0),
                    event.inputBuffer.sampleRate
                );
                if (!window.linguaChat.sendGeminiAudio(audio)) {
                    finishTranscription(session, "Gemini audio could not be sent. Check the chat connection.");
                }
            };
            source.connect(processor);
            processor.connect(mutedOutput);
            mutedOutput.connect(context.destination);
            reportTranscription(session);
        } catch (exception) {
            if (session.active) finishTranscription(session, exception.message || "Could not start Gemini transcription.");
        }
    }

    function scheduleGeminiSilenceFlush(session) {
        window.clearTimeout(session.silenceTimer);
        session.silenceTimer = window.setTimeout(() => {
            if (!session.active) return;
            if (session.pendingText.trim()) sendReadySpeechChunks(session, true);
            if (session.interimText.trim() || session.geminiInterimSentLength > 0) {
                const fallback = session.interimText;
                const interimText = session.geminiInterimRawText || fallback;
                const fallbackFullText = session.geminiFinalText && interimText.startsWith(session.geminiFinalText)
                    ? interimText
                    : appendSpeechText(session.geminiFinalText, interimText);
                session.interimText = "";
                if (fallback.trim()) {
                    session.pendingText = appendSpeechText(session.pendingText, fallback);
                    sendReadySpeechChunks(session, true);
                }
                if (!session.pendingText) {
                    session.geminiFinalText = fallbackFullText;
                    session.geminiSentLength = session.geminiFinalText.length;
                    session.geminiInterimRawText = "";
                    session.geminiInterimSentLength = 0;
                    session.geminiInterimIncludesFinalBase = false;
                }
            }
            reportTranscription(session);
        }, 2500);
    }

    function handleGeminiTranscription(event) {
        const session = transcription;
        if (!session?.active || !session.useGemini) return;
        if (event.detail.type === "connecting") {
            session.geminiConnecting = true;
            reportTranscription(session);
            return;
        }
        if (event.detail.type === "ready") {
            if (event.detail.rotated) {
                session.pendingText = appendSpeechText(session.pendingText, session.interimText);
                session.interimText = "";
                sendReadySpeechChunks(session, true);
                session.geminiFinalText = "";
                session.geminiSentLength = 0;
                session.geminiInterimRawText = "";
                session.geminiInterimSentLength = 0;
                session.geminiInterimIncludesFinalBase = false;
            }
            session.geminiConnecting = false;
            reportTranscription(session);
            return;
        }
        if (event.detail.type === "rotating") {
            session.pendingText = appendSpeechText(session.pendingText, session.interimText);
            session.interimText = "";
            sendReadySpeechChunks(session, true);
            session.geminiConnecting = true;
            reportTranscription(session);
            return;
        }
        if (event.detail.type === "error") {
            finishTranscription(session, event.detail.message || "Gemini transcription failed.");
            return;
        }
        if (event.detail.type === "interim") {
            session.geminiInterimRawText = (event.detail.text || "").trimStart();
            session.geminiInterimIncludesFinalBase = Boolean(
                session.geminiFinalText && session.geminiInterimRawText.startsWith(session.geminiFinalText)
            );
            const remainder = getCumulativeSpeechRemainder(
                session.geminiInterimRawText,
                session.geminiInterimIncludesFinalBase
                    ? Math.max(session.geminiSentLength, session.geminiInterimSentLength)
                    : session.geminiInterimSentLength
            );
            session.geminiInterimSentLength = remainder.sentLength;
            session.interimText = remainder.pendingText;
            sendReadyGeminiInterimChunks(session);
            reportTranscription(session);
            scheduleGeminiSilenceFlush(session);
            return;
        }
        if (event.detail.type !== "final" || !event.detail.text) return;

        const finalText = event.detail.text.trimStart();
        let sentLength = session.geminiSentLength;
        if (session.geminiInterimSentLength > 0 && finalText.startsWith(session.geminiFinalText)) {
            const suffix = finalText.slice(session.geminiFinalText.length);
            const trimmedSuffix = suffix.trimStart();
            const leadingWhitespace = suffix.length - trimmedSuffix.length;
            if (session.geminiInterimIncludesFinalBase) {
                const sentInterimPrefix = session.geminiInterimRawText.slice(0, session.geminiInterimSentLength);
                sentLength = Math.max(sentLength, commonPrefixLength(sentInterimPrefix, finalText));
            } else {
                const sentInterim = session.geminiInterimRawText
                    .slice(0, session.geminiInterimSentLength)
                    .trimStart();
                sentLength = Math.max(
                    sentLength,
                    session.geminiFinalText.length + leadingWhitespace + commonPrefixLength(sentInterim, trimmedSuffix)
                );
            }
        }
        const remainder = getCumulativeSpeechRemainder(finalText, sentLength);
        session.geminiFinalText = remainder.cumulative;
        session.geminiSentLength = remainder.sentLength;
        session.pendingText = remainder.pendingText;
        session.interimText = "";
        session.geminiInterimRawText = "";
        session.geminiInterimSentLength = 0;
        session.geminiInterimIncludesFinalBase = false;
        sendReadySpeechChunks(session);
        scheduleGeminiSilenceFlush(session);
    }

    document.addEventListener("lingua:gemini-transcription", handleGeminiTranscription);

    function finishTranscription(session, error) {
        if (transcription !== session) return;
        if (session.pendingText || session.interimText) {
            session.pendingText = appendSpeechText(session.pendingText, session.interimText);
            session.interimText = "";
            sendReadySpeechChunks(session, true);
        }
        session.active = false;
        window.clearTimeout(session.silenceTimer);
        if (session.useGemini && !session.geminiStopSent) {
            session.geminiStopSent = true;
            window.linguaChat?.stopGeminiTranscription();
        }
        session.audioProcessor?.disconnect();
        session.audioSource?.disconnect();
        session.mutedOutput?.disconnect();
        if (session.audioContext && session.audioContext.state !== "closed") {
            void session.audioContext.close().catch(exception =>
                showCallMessage(`Could not close the audio capture: ${exception.message}`));
        }
        const capture = systemAudioCapture?.stream === session.stream ? systemAudioCapture : undefined;
        if (capture) {
            systemAudioCapture = undefined;
            screenShareEnabled = false;
            if (room) {
                void room.localParticipant.unpublishTrack(capture.videoTrack, false)
                    .catch(exception => showCallMessage(`Could not stop screen sharing: ${exception.message}`));
                detachTrack(room.localParticipant, Track.Source.ScreenShare);
            }
        }
        if (session.localTracks) session.localTracks.forEach(track => track.stop());
        else if (session.stream) session.stream.getTracks().forEach(track => track.stop());
        transcription = undefined;
        reportTranscription(session, error || (session.pendingText ? "Some recognized text could not be sent." : undefined));
        updateTranscriptionButtons();
        updateControlLabels();
    }

    function startRecognition(session) {
        if (!session.active) return;
        const Recognition = speechRecognitionConstructor();
        if (!Recognition) {
            finishTranscription(session, "Speech recognition is not supported in this browser. Try a recent version of Chrome or Edge.");
            return;
        }

        session.interimSegments = [];
        session.finalResultIndexes = new Set();
        const recognition = new Recognition();
        session.recognition = recognition;
        recognition.lang = session.language.replaceAll("_", "-");
        recognition.continuous = true;
        recognition.interimResults = true;
        recognition.onresult = event => {
            if (!session.active) return;
            const interim = collectSpeechInterim(session.interimSegments, event.results, event.resultIndex);
            for (let index = event.resultIndex; index < event.results.length; index++) {
                const result = event.results[index];
                const transcript = result[0]?.transcript?.trim();
                if (!transcript) continue;
                if (result.isFinal) {
                    if (!session.finalResultIndexes.has(index)) {
                        if (session.pendingText) {
                            session.pendingText = addTerminalPunctuation(session.pendingText, session.language, "comma");
                        }
                        session.pendingText = appendSpeechText(session.pendingText, transcript);
                        session.finalResultIndexes.add(index);
                    }
                }
            }
            session.interimSegments = interim.segments;
            session.interimText = interim.text;
            sendReadySpeechChunks(session);
            window.clearTimeout(session.silenceTimer);
            session.silenceTimer = window.setTimeout(() => {
                if (!session.active || !session.recognition) return;
                session.flushOnEnd = true;
                try {
                    session.recognition.stop();
                } catch (exception) {
                    if (exception.name !== "InvalidStateError") finishTranscription(session, exception.message);
                }
            }, 2500);
        };
        recognition.onerror = event => {
            if (["no-speech", "aborted"].includes(event.error) && session.active) return;
            if (session.active) finishTranscription(session, `Speech recognition error: ${event.error}.`);
        };
        recognition.onend = () => {
            if (session.recognition !== recognition) return;
            session.recognition = undefined;
            if (!session.active) return;
            session.pendingText = appendSpeechText(session.pendingText, session.interimText);
            session.interimText = "";
            if (session.flushOnEnd) {
                session.pendingText = addTerminalPunctuation(session.pendingText, session.language, "period");
                sendReadySpeechChunks(session, true);
                session.flushOnEnd = false;
            }
            if (session.track && session.track.readyState !== "live") {
                finishTranscription(session);
                return;
            }
            window.setTimeout(() => startRecognition(session), 150);
        };

        try {
            if (session.track) recognition.start(session.track);
            else recognition.start();
        } catch (exception) {
            finishTranscription(session, exception.message || "Could not start speech recognition.");
        }
    }

    function stopTranscription(session = transcription) {
        if (!session || !session.active) return;
        window.clearTimeout(session.silenceTimer);
        const recognition = session.recognition;
        session.recognition = undefined;
        if (recognition) {
            try {
                recognition.stop();
            } catch (exception) {
                if (exception.name !== "InvalidStateError") reportTranscription(session, exception.message);
            }
        }
        session.pendingText = appendSpeechText(session.pendingText, session.interimText);
        session.interimText = "";
        session.pendingText = addTerminalPunctuation(session.pendingText, session.language, "period");
        sendReadySpeechChunks(session, true);
        finishTranscription(session);
    }

    function beginTranscription(kind, language, targetLanguage, track, stream, localTracks) {
        if (transcription) {
            showCallMessage("Stop the current transcription before starting another one.");
            return false;
        }
        transcription = {
            active: true,
            kind,
            language,
            targetLanguage,
            track,
            stream,
            localTracks,
            pendingText: "",
            interimText: "",
            useGemini: geminiSttEnabled,
            geminiConnecting: geminiSttEnabled,
            geminiFinalText: "",
            geminiSentLength: 0,
            geminiInterimRawText: "",
            geminiInterimSentLength: 0,
            geminiInterimIncludesFinalBase: false,
            flushOnEnd: false
        };
        updateTranscriptionButtons();
        reportTranscription(transcription);
        if (transcription.useGemini) void startGeminiAudioCapture(transcription);
        else startRecognition(transcription);
        return true;
    }

    function resolveLiveKitUrl(configuredUrl) {
        const match = window.location.hostname.match(/^(.+)-8080\.(.+)$/);
        return match
            ? `wss://${match[1]}-7880.${match[2]}`
            : configuredUrl;
    }

    function attachTrack(track, participant, local = false) {
        const source = track.source || (track.kind === Track.Kind.Audio ? Track.Source.Microphone : Track.Source.Camera);
        const selector = `[data-identity="${CSS.escape(participant.identity)}"][data-source="${CSS.escape(source)}"]`;
        if (grid.querySelector(selector)) return;
        const tile = document.createElement("div");
        grid.querySelector(".video-placeholder")?.remove();
        tile.className = "video-tile";
        tile.dataset.identity = participant.identity;
        tile.dataset.source = source;
        const name = document.createElement("span");
        name.className = "participant-name";
        name.textContent = participant.name || participant.identity;
        tile.append(name);
        if (!local && source === Track.Source.ScreenShare) {
            tile.id = `screen-share-tile-${++screenShareTileId}`;
            const fullscreenButton = document.createElement("button");
            fullscreenButton.type = "button";
            fullscreenButton.className = "button-secondary screen-share-fullscreen-button !min-h-9 !px-2.5 !text-xs";
            fullscreenButton.dataset.fullscreenTarget = tile.id;
            fullscreenButton.dataset.expandLabel = "View shared screen fullscreen";
            fullscreenButton.dataset.exitLabel = "Exit shared screen fullscreen";
            fullscreenButton.dataset.fullscreenText = "Fullscreen";
            fullscreenButton.dataset.exitText = "Exit fullscreen";
            fullscreenButton.setAttribute("aria-label", fullscreenButton.dataset.expandLabel);
            fullscreenButton.setAttribute("aria-pressed", "false");
            fullscreenButton.title = fullscreenButton.dataset.expandLabel;
            fullscreenButton.innerHTML = '<span data-fullscreen-icon-slot><i data-lucide="maximize-2" class="h-4 w-4"></i></span><span data-fullscreen-label>Fullscreen</span>';
            tile.append(fullscreenButton);
        }
        if (track.kind === Track.Kind.Video) {
            const element = track.attach();
            element.autoplay = true;
            element.playsInline = true;
            tile.prepend(element);
        } else {
            const element = track.attach();
            element.autoplay = true;
            element.dataset.audioIdentity = participant.identity;
            tile.append(element);
            element.hidden = true;
        }
        if (local) tile.classList.add("local-video");
        grid.append(tile);
        window.lucide?.createIcons({ root: tile });
    }

    function detachParticipant(participant) {
        grid.querySelectorAll(`[data-identity="${CSS.escape(participant.identity)}"]`).forEach(removeTile);
    }

    function detachTrack(participant, source) {
        const selector = `[data-identity="${CSS.escape(participant.identity)}"][data-source="${CSS.escape(source)}"]`;
        const tile = grid.querySelector(selector);
        if (tile) removeTile(tile);
    }

    function removeTile(tile) {
        void closeFullscreen(tile).catch(exception => showCallMessage(`Could not exit fullscreen: ${exception.message}`));
        tile.remove();
    }

    function setButtonState(button, label, icon, enabled) {
        button.setAttribute("aria-pressed", String(enabled));
        button.innerHTML = `<i data-lucide="${icon}" class="h-4 w-4"></i>${label}`;
        window.lucide?.createIcons();
    }

    function updateControlLabels() {
        setButtonState(microphoneButton, microphoneEnabled ? "Mic on" : "Mic off",
            microphoneEnabled ? "mic" : "mic-off", microphoneEnabled);
        setButtonState(cameraButton, cameraEnabled ? "Camera on" : "Camera off",
            cameraEnabled ? "video" : "video-off", cameraEnabled);
        setButtonState(screenShareButton, screenShareEnabled ? "Stop sharing" : "Share screen",
            screenShareEnabled ? "monitor-off" : "monitor-up", screenShareEnabled);
    }

    function showCallMessage(message) {
        error.textContent = message;
        error.classList.remove("hidden");
    }

    document.addEventListener("lingua:fullscreen-error", event => {
        if (event.detail.targetId?.startsWith("screen-share-tile-")) showCallMessage(event.detail.message);
    });

    // This cleanup hook is called by the room-leave flow before navigating away.
    async function disconnectCall() {
        stopTranscription();
        if (room) await room.disconnect();
        room = undefined;
        systemAudioCapture = undefined;
        grid.querySelectorAll(".video-tile").forEach(removeTile);
        controls.classList.add("hidden");
        leaveButton.classList.add("hidden");
        joinButton.classList.remove("hidden");
        joinButton.disabled = false;
        microphoneEnabled = false;
        cameraEnabled = false;
        screenShareEnabled = false;
        error.classList.add("hidden");
        grid.innerHTML = '<div class="video-placeholder"><span class="grid h-12 w-12 place-items-center rounded-2xl bg-slate-800 text-slate-400"><i data-lucide="users" class="h-5 w-5"></i></span><p class="mt-3 text-sm font-medium text-slate-300">Your call is ready</p><p class="mt-1 text-xs text-slate-500">Join to connect with this room.</p></div>';
        window.lucide?.createIcons();
        updateControlLabels();
        updateTranscriptionButtons();
    }

    function isMediaDeviceError(exception) {
        return [
            "NotFoundError",
            "DevicesNotFoundError",
            "NotAllowedError",
            "PermissionDeniedError",
            "NotReadableError",
            "TrackStartError",
            "OverconstrainedError"
        ].includes(exception.name);
    }

    async function publishAvailableMedia() {
        const issues = [];
        for (const kind of ["audio", "video"]) {
            try {
                const tracks = await room.localParticipant.createTracks({
                    audio: kind === "audio",
                    video: kind === "video"
                });
                for (const track of tracks) {
                    await room.localParticipant.publishTrack(track);
                    attachTrack(track, room.localParticipant, true);
                }
                if (kind === "audio" && tracks.length) microphoneEnabled = true;
                if (kind === "video" && tracks.length) cameraEnabled = true;
            } catch (exception) {
                if (!isMediaDeviceError(exception)) throw exception;
                issues.push(kind === "audio" ? "microphone" : "camera");
            }
        }
        updateControlLabels();
        return issues;
    }

    async function toggleDevice(kind) {
        const enabled = kind === "audio" ? !microphoneEnabled : !cameraEnabled;
        const button = kind === "audio" ? microphoneButton : cameraButton;
        button.disabled = true;
        error.classList.add("hidden");
        try {
            const publication = kind === "audio"
                ? await room.localParticipant.setMicrophoneEnabled(enabled)
                : await room.localParticipant.setCameraEnabled(enabled);
            if (publication?.track) attachTrack(publication.track, room.localParticipant, true);
            if (!enabled) {
                detachTrack(room.localParticipant, kind === "audio" ? Track.Source.Microphone : Track.Source.Camera);
            }
            if (kind === "audio") microphoneEnabled = enabled;
            else cameraEnabled = enabled;
            if (kind === "audio" && !enabled && transcription?.kind === "microphone") {
                stopTranscription();
            }
            updateControlLabels();
            updateTranscriptionButtons();
        } catch (exception) {
            if (!isMediaDeviceError(exception)) {
                showCallMessage(exception.message);
            } else {
                const device = kind === "audio" ? "microphone" : "camera";
                showCallMessage(`${device} is unavailable. Check browser permissions or connect a device.`);
            }
        } finally {
            button.disabled = false;
        }
    }

    async function toggleScreenShare() {
        const enabled = !screenShareEnabled;
        screenShareButton.disabled = true;
        error.classList.add("hidden");
        try {
            const publication = await room.localParticipant.setScreenShareEnabled(enabled);
            if (publication?.track) attachTrack(publication.track, room.localParticipant, true);
            if (!enabled) detachTrack(room.localParticipant, Track.Source.ScreenShare);
            screenShareEnabled = enabled;
            updateControlLabels();
        } catch (exception) {
            if (exception.name === "AbortError") {
                showCallMessage("Screen sharing was cancelled.");
            } else if (isMediaDeviceError(exception) || exception.name === "NotSupportedError") {
                showCallMessage("Screen sharing is not available in this browser.");
            } else {
                showCallMessage(exception.message);
            }
        } finally {
            screenShareButton.disabled = false;
        }
    }

    async function toggleMicrophoneTranscription() {
        if (transcription?.kind === "microphone") {
            stopTranscription();
            return;
        }
        if (transcription) {
            showCallMessage("Stop the current transcription before starting microphone translation.");
            return;
        }
        if (!microphoneEnabled) return;
        const microphoneTrack = geminiSttEnabled
            ? room.localParticipant.getTrackPublication(Track.Source.Microphone)?.track?.mediaStreamTrack
            : undefined;
        if (geminiSttEnabled && !microphoneTrack) {
            showCallMessage("The microphone audio track is not available for Gemini transcription.");
            return;
        }
        beginTranscription("microphone", sourceLanguage.value, targetLanguage.value, microphoneTrack);
    }

    async function toggleSystemAudioTranslation() {
        if (transcription?.kind === "system") {
            await stopSystemAudioCapture();
            return;
        }
        if (transcription) {
            showCallMessage("Stop the current transcription before starting system audio translation.");
            return;
        }
        if (!navigator.mediaDevices?.getDisplayMedia) {
            showCallMessage("System audio capture is not available in this browser.");
            return;
        }
        if (screenShareEnabled) {
            showCallMessage("Stop the current screen share before starting system audio translation.");
            return;
        }

        systemAudioButton.disabled = true;
        error.classList.add("hidden");
        let localTracks = [];
        let publishedVideoTrack;
        try {
            localTracks = await room.localParticipant.createScreenTracks({ audio: true });
            const videoTrack = localTracks.find(track => track.kind === Track.Kind.Video);
            const audioTrack = localTracks.find(track => track.kind === Track.Kind.Audio);
            if (!audioTrack) {
                localTracks.forEach(track => track.stop());
                showCallMessage("No system audio was shared. Choose a tab or screen and enable audio in the browser picker.");
                return;
            }
            if (!videoTrack) throw new Error("The browser did not provide a screen video track.");
            await room.localParticipant.publishTrack(videoTrack, { source: Track.Source.ScreenShare });
            publishedVideoTrack = videoTrack;
            const stream = new MediaStream(localTracks.map(track => track.mediaStreamTrack));
            systemAudioCapture = { stream, localTracks, videoTrack };
            screenShareEnabled = true;
            updateControlLabels();
            videoTrack.mediaStreamTrack.addEventListener("ended", () => {
                if (systemAudioCapture?.stream === stream) void stopSystemAudioCapture(false);
            }, { once: true });
            audioTrack.mediaStreamTrack.addEventListener("ended", () => {
                if (systemAudioCapture?.stream === stream) void stopSystemAudioCapture();
            }, { once: true });
            beginTranscription("system", sourceLanguage.value, targetLanguage.value,
                audioTrack.mediaStreamTrack, stream, localTracks);
        } catch (exception) {
            systemAudioCapture = undefined;
            if (publishedVideoTrack) {
                try {
                    await room.localParticipant.unpublishTrack(publishedVideoTrack, false);
                } catch (unpublishException) {
                    showCallMessage(`Could not stop screen sharing: ${unpublishException.message}`);
                }
            }
            localTracks.forEach(track => track.stop());
            screenShareEnabled = false;
            updateControlLabels();
            if (exception.name === "AbortError") {
                showCallMessage("Screen sharing was cancelled.");
            } else if (isMediaDeviceError(exception) || exception.name === "NotSupportedError") {
                showCallMessage("Screen and system audio sharing are not available in this browser.");
            } else {
                showCallMessage(exception.message || "Could not capture system audio.");
            }
        } finally {
            systemAudioButton.disabled = false;
        }
    }

    async function stopSystemAudioCapture(unpublish = true) {
        const capture = systemAudioCapture;
        if (!capture) {
            if (transcription?.kind === "system") stopTranscription();
            return;
        }
        systemAudioCapture = undefined;
        if (unpublish && room) {
            try {
                await room.localParticipant.unpublishTrack(capture.videoTrack, false);
            } catch (exception) {
                showCallMessage(`Could not stop screen sharing: ${exception.message}`);
            }
        }
        if (transcription?.stream === capture.stream) stopTranscription();
        else capture.localTracks.forEach(track => track.stop());
        screenShareEnabled = false;
        if (room) detachTrack(room.localParticipant, Track.Source.ScreenShare);
        updateControlLabels();
        updateTranscriptionButtons();
    }

    microphoneButton.addEventListener("click", () => toggleDevice("audio"));
    cameraButton.addEventListener("click", () => toggleDevice("video"));
    screenShareButton.addEventListener("click", toggleScreenShare);
    speechButton.addEventListener("click", toggleMicrophoneTranscription);
    systemAudioButton.addEventListener("click", toggleSystemAudioTranslation);

    joinButton.addEventListener("click", async () => {
        joinButton.disabled = true;
        error.classList.add("hidden");
        try {
            const response = await window.apiRequest(`/api/livekit/token?roomId=${encodeURIComponent(app.dataset.roomId)}`, { method: "POST" });
            if (!response.ok) throw new Error(await window.readProblem(response));
            const credentials = await response.json();
            room = new Room();
            // WebRTC track events add/remove participant tiles and screen-share controls.
            room.on(RoomEvent.TrackSubscribed, (track, publication, participant) => attachTrack(track, participant));
            room.on(RoomEvent.TrackUnsubscribed, (track, publication, participant) => {
                track.detach().forEach(element => element.remove());
                detachTrack(participant, track.source || (track.kind === Track.Kind.Audio ? Track.Source.Microphone : Track.Source.Camera));
            });
            room.on(RoomEvent.LocalTrackPublished, publication => {
                if (publication.track) attachTrack(publication.track, room.localParticipant, true);
            });
            room.on(RoomEvent.LocalTrackUnpublished, publication => {
                const source = publication.source;
                if (publication.track) publication.track.detach().forEach(element => element.remove());
                if (source) detachTrack(room.localParticipant, source);
                if (source === Track.Source.Microphone) microphoneEnabled = false;
                if (source === Track.Source.Camera) cameraEnabled = false;
                if (source === Track.Source.ScreenShare) screenShareEnabled = false;
                if (source === Track.Source.Microphone && transcription?.kind === "microphone") {
                    stopTranscription();
                }
                if (source === Track.Source.ScreenShare) {
                    if (systemAudioCapture?.videoTrack === publication.track) {
                        void stopSystemAudioCapture(false);
                    } else {
                        screenShareEnabled = false;
                    }
                }
                updateControlLabels();
                updateTranscriptionButtons();
            });
            room.on(RoomEvent.ParticipantDisconnected, detachParticipant);
            await room.connect(resolveLiveKitUrl(credentials.serverUrl), credentials.token);
            const unavailableDevices = await publishAvailableMedia();
            if (unavailableDevices.length) {
                showCallMessage(`Connected without ${unavailableDevices.join(" and ")}. You can still use the call controls or share your screen.`);
            }
            joinButton.classList.add("hidden");
            leaveButton.classList.remove("hidden");
            controls.classList.remove("hidden");
            updateTranscriptionButtons();
        } catch (exception) {
            showCallMessage(exception.message);
            joinButton.disabled = false;
            if (room) await room.disconnect();
            room = undefined;
        }
    });

    leaveButton.addEventListener("click", disconnectCall);
    window.linguaCall = { disconnect: disconnectCall, stopTranscription };
}
