const root = document.querySelector("#chat-app");
const toggleButton = document.querySelector("#toggle-system-audio");

if (root && toggleButton) {
    const roomId = root.dataset.roomId;
    const modeSelect = document.querySelector("#audio-capture-mode");
    const deviceSelect = document.querySelector("#audio-device-select");
    const sourceSelect = document.querySelector("#audio-source-language");
    const audioTargetSelect = document.querySelector("#audio-target-language");
    const preferredLanguageSelect = document.querySelector("#preferred-language");
    const targetSelect = audioTargetSelect || preferredLanguageSelect;
    const autoListenCheckbox = document.querySelector("#auto-listen-meeting");
    const shareToChatCheckbox = document.querySelector("#share-captions-to-chat");
    const clearButton = document.querySelector("#clear-captions");
    const statusLine = document.querySelector("#caption-status");
    const transcriptsBox = document.querySelector("#live-transcripts");
    const translationsBox = document.querySelector("#live-translations");
    const transcriptLangBadge = document.querySelector("#transcript-lang-badge");
    const translationLangBadge = document.querySelector("#translation-lang-badge");

    const RMS_POLL_MS = 60;
    const SPEECH_RMS_THRESHOLD = 0.012;
    const PAUSE_FLUSH_MS = 600;
    const MIN_SPEECH_SEGMENT_MS = 1000;
    const MAX_SEGMENT_MS = 4500;
    const SILENCE_RESET_MS = 2500;
    const SENTENCE_FINALIZE_IDLE_MS = 2200;
    const RECORDER_AUDIO_BITS_PER_SECOND = 32000;
    const MAX_IN_FLIGHT = 2;
    const MAX_QUEUED_CHUNKS = 3;
    const MAX_RENDERED_CAPTIONS = 100;

    function updateLanguageBadges() {
        if (transcriptLangBadge && sourceSelect) {
            transcriptLangBadge.textContent = (sourceSelect.value || "auto").toUpperCase();
        }
        if (translationLangBadge && targetSelect) {
            translationLangBadge.textContent = (targetSelect.value || "en").toUpperCase();
        }
    }

    let targetOverridden = false;
    sourceSelect?.addEventListener("change", updateLanguageBadges);
    audioTargetSelect?.addEventListener("change", () => {
        targetOverridden = true;
        updateLanguageBadges();
    });
    preferredLanguageSelect?.addEventListener("change", () => {
        if (!targetOverridden && audioTargetSelect) {
            audioTargetSelect.value = preferredLanguageSelect.value;
        }
        updateLanguageBadges();
    });
    updateLanguageBadges();

    let isListening = false;
    let activeMode = modeSelect?.value || "meeting";
    let isInCall = false;
    let activeSessionId = 0;
    let displayStream = null;
    let audioStream = null;
    let audioContext = null;
    let analyserNode = null;
    let meetingDestinationNode = null;
    let rmsIntervalId = null;
    let activeRecorder = null;
    let segmentStartedAt = 0;
    let hasSpeechInSegment = false;
    let lastSpeechAt = 0;
    let mimeType = "";
    let uploadQueue = [];
    let inFlightCount = 0;
    let nextChunkSeq = 0;
    let nextRenderSeq = 1;
    const pendingResults = new Map();
    let activeUtterance = null;
    let isSyncingScroll = false;

    const remoteTracks = new Map();
    const meetingConnectedSources = new Map();

    function setStatus(message, isError = false) {
        statusLine.textContent = message;
        statusLine.classList.toggle("text-rose-600", isError);
        statusLine.classList.toggle("text-slate-500", !isError);
    }

    function updateButtonUi(active) {
        toggleButton.setAttribute("aria-pressed", String(active));
        toggleButton.innerHTML = active
            ? '<i data-lucide="square" class="h-4 w-4"></i>Stop listening'
            : '<i data-lucide="headphones" class="h-4 w-4"></i>Start live translation';
        window.lucide?.createIcons();
    }

    function pickSupportedMimeType() {
        if (typeof MediaRecorder?.isTypeSupported !== "function") return "";
        const candidates = [
            "audio/webm;codecs=opus",
            "audio/webm",
            "audio/ogg;codecs=opus",
            "audio/ogg"
        ];
        return candidates.find(type => MediaRecorder.isTypeSupported(type)) || "";
    }

    function createRecorder(stream, selectedMimeType) {
        const attempts = [];
        if (selectedMimeType) {
            attempts.push({ mimeType: selectedMimeType, audioBitsPerSecond: RECORDER_AUDIO_BITS_PER_SECOND });
            attempts.push({ mimeType: selectedMimeType });
        } else {
            attempts.push({ audioBitsPerSecond: RECORDER_AUDIO_BITS_PER_SECOND });
        }
        attempts.push(undefined);

        let lastError;
        for (const options of attempts) {
            try {
                return options ? new MediaRecorder(stream, options) : new MediaRecorder(stream);
            } catch (exception) {
                lastError = exception;
            }
        }
        throw lastError;
    }

    function filenameForMimeType(type) {
        return type && type.includes("ogg") ? "chunk.ogg" : "chunk.webm";
    }

    function measureRms(buffer) {
        let sum = 0;
        for (let index = 0; index < buffer.length; index += 1) {
            const sample = buffer[index];
            sum += sample * sample;
        }
        return Math.sqrt(sum / buffer.length);
    }

    async function refreshAudioDevices() {
        if (!deviceSelect || !navigator.mediaDevices?.enumerateDevices) return;
        try {
            const devices = await navigator.mediaDevices.enumerateDevices();
            const inputs = devices.filter(device => device.kind === "audioinput");
            const previousValue = deviceSelect.value;
            deviceSelect.replaceChildren();

            if (inputs.length === 0) {
                const option = document.createElement("option");
                option.value = "";
                option.textContent = "No audio input devices found";
                deviceSelect.append(option);
                return;
            }

            inputs.forEach((device, index) => {
                const option = document.createElement("option");
                option.value = device.deviceId;
                option.textContent = device.label || `Audio input ${index + 1}`;
                deviceSelect.append(option);
            });
            if (previousValue && inputs.some(device => device.deviceId === previousValue)) {
                deviceSelect.value = previousValue;
            } else {
                const preferredLoopback = inputs.find(device =>
                    /stereo mix|loopback|blackhole|vb-audio|cable|monitor/i.test(device.label || ""));
                if (preferredLoopback) deviceSelect.value = preferredLoopback.deviceId;
            }
        } catch {
            // Ignore device enumeration failures before permission grant
        }
    }

    function connectRemoteTrackToMeetingGraph(trackId, entry) {
        if (!isListening || activeMode !== "meeting" || !audioContext || !analyserNode || !meetingDestinationNode) {
            return;
        }
        if (meetingConnectedSources.has(trackId)) return;
        try {
            const source = audioContext.createMediaStreamSource(new MediaStream([entry.mediaStreamTrack]));
            source.connect(analyserNode);
            source.connect(meetingDestinationNode);
            meetingConnectedSources.set(trackId, source);
        } catch {
            // Ignore invalid/ended tracks
        }
    }

    function disconnectRemoteTrackFromMeetingGraph(trackId) {
        const source = meetingConnectedSources.get(trackId);
        if (source) {
            try {
                source.disconnect();
            } catch {
                // Ignore disconnect errors
            }
            meetingConnectedSources.delete(trackId);
        }
    }

    function startVadMonitor(hasAnalyser) {
        if (!hasAnalyser || !analyserNode) {
            hasSpeechInSegment = true;
            return;
        }
        const pcmBuffer = new Float32Array(analyserNode.fftSize);
        rmsIntervalId = window.setInterval(() => {
            if (!analyserNode || !isListening) return;
            analyserNode.getFloatTimeDomainData(pcmBuffer);
            const rms = measureRms(pcmBuffer);
            const now = Date.now();
            if (rms >= SPEECH_RMS_THRESHOLD) {
                hasSpeechInSegment = true;
                lastSpeechAt = now;
            }
            if (activeRecorder?.state === "recording") {
                const elapsed = now - segmentStartedAt;
                if (hasSpeechInSegment && elapsed >= MIN_SPEECH_SEGMENT_MS && (now - lastSpeechAt) >= PAUSE_FLUSH_MS) {
                    activeRecorder.stop();
                } else if (hasSpeechInSegment && elapsed >= MAX_SEGMENT_MS) {
                    activeRecorder.stop();
                } else if (!hasSpeechInSegment && elapsed >= SILENCE_RESET_MS) {
                    activeRecorder.stop();
                }
            }
        }, RMS_POLL_MS);
    }

    function createCaptionElement(langCode, text, timestamp, isTranslation) {
        const item = document.createElement("article");
        item.className = isTranslation ? "caption-item caption-item-translated" : "caption-item";

        const meta = document.createElement("div");
        meta.className = "flex items-center justify-between gap-2 text-xs text-slate-400";

        const langBadge = document.createElement("span");
        langBadge.className = isTranslation
            ? "rounded-full bg-indigo-100 px-2 py-0.5 font-semibold uppercase text-indigo-800"
            : "rounded-full bg-slate-100 px-2 py-0.5 font-semibold uppercase text-slate-700";
        langBadge.textContent = langCode;

        const time = document.createElement("time");
        time.textContent = timestamp;

        meta.append(langBadge, time);

        const body = document.createElement("p");
        body.className = isTranslation
            ? "mt-1.5 text-sm font-medium leading-6 text-indigo-950"
            : "mt-1.5 text-sm leading-6 text-slate-800";
        body.textContent = text;

        item.append(meta, body);
        return { item, langBadge, body };
    }

    function isCjkLanguage(lang) {
        return /^(ja|zh)/i.test(lang || "");
    }

    function mergeSentenceText(existing, incoming, lang) {
        const left = (existing || "").trim();
        let right = (incoming || "").trim();
        if (!left) return right;
        if (!right) return left;

        const maxOverlap = Math.min(12, left.length, right.length);
        for (let len = maxOverlap; len >= 3; len -= 1) {
            if (left.endsWith(right.slice(0, len))) {
                right = right.slice(len).trimStart();
                break;
            }
        }
        if (!right) return left;

        const lastChar = left.charAt(left.length - 1);
        const firstChar = right.charAt(0);
        const joinWithoutSpace = isCjkLanguage(lang) && !(/[A-Za-z0-9]/.test(lastChar) && /[A-Za-z0-9]/.test(firstChar));
        return joinWithoutSpace ? `${left}${right}` : `${left} ${right}`;
    }

    function isSentenceComplete(text, lang) {
        const trimmed = (text || "").trim();
        if (!trimmed) return false;
        if (/[。！？.!?]["'」』）)]*$/u.test(trimmed)) return true;
        return trimmed.length >= (isCjkLanguage(lang) ? 100 : 200);
    }

    function trimAndScrollPane(container) {
        while (container.children.length > MAX_RENDERED_CAPTIONS) {
            container.firstElementChild?.remove();
        }
        container.scrollTop = container.scrollHeight;
    }

    function scrollBothPanes() {
        isSyncingScroll = true;
        if (transcriptsBox) trimAndScrollPane(transcriptsBox);
        if (translationsBox) trimAndScrollPane(translationsBox);
        window.requestAnimationFrame(() => {
            isSyncingScroll = false;
        });
    }

    function finalizeActiveUtterance() {
        if (!activeUtterance || activeUtterance.finalized) return;
        const utterance = activeUtterance;
        if (utterance.finalizeTimerId !== null) {
            window.clearTimeout(utterance.finalizeTimerId);
            utterance.finalizeTimerId = null;
        }
        utterance.finalized = true;
        utterance.transcriptEl.classList.remove("caption-item-live");
        utterance.translationEl.classList.remove("caption-item-live");
        const finalizedText = utterance.text;
        const finalizedSource = utterance.sourceLanguage;
        activeUtterance = null;

        if (shareToChatCheckbox?.checked && roomId && finalizedText) {
            void window.apiRequest("/api/audio-translations/chat", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    roomId,
                    transcript: finalizedText,
                    sourceLanguage: finalizedSource
                })
            }).catch(() => {});
        }
    }

    async function retranslateActiveUtterance(utterance) {
        const source = utterance.sourceLanguage || "auto";
        const target = utterance.targetLanguage || "en";
        if (source.toLowerCase() === target.toLowerCase()) {
            utterance.translationBodyEl.textContent = utterance.text;
            scrollBothPanes();
            return;
        }
        const callSeq = ++utterance.retranslateSeq;
        try {
            const response = await window.apiRequest("/api/text-translations", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    text: utterance.text,
                    sourceLanguage: source,
                    targetLanguage: target
                })
            });
            if (!response.ok) {
                setStatus(await window.readProblem(response), true);
                return;
            }
            const data = await response.json();
            if (callSeq === utterance.retranslateSeq && utterance.sessionId === activeSessionId && data.translatedText) {
                utterance.translationBodyEl.textContent = data.translatedText;
                scrollBothPanes();
                if (isListening) setStatus(listeningStatusText());
            }
        } catch {
            // Keep existing translation on transient failure
        }
    }

    function renderCaption(result, sessionId) {
        if (!transcriptsBox || !translationsBox) return;
        document.querySelector("#empty-transcripts")?.remove();
        document.querySelector("#empty-translations")?.remove();

        const effectiveSource = result.sourceLanguage || sourceSelect?.value || "auto";
        const effectiveTarget = result.targetLanguage || targetSelect?.value || "en";
        if (result.translationError) {
            setStatus(result.translationError, true);
        }

        if (activeUtterance && (activeUtterance.targetLanguage !== effectiveTarget || activeUtterance.finalized)) {
            finalizeActiveUtterance();
        }

        if (!activeUtterance) {
            const timestamp = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit" });
            const originalCard = createCaptionElement(effectiveSource, result.transcript, timestamp, false);
            const translatedText = result.translatedText || (result.translationError ? "(Translation unavailable)" : result.transcript);
            const translationCard = createCaptionElement(effectiveTarget, translatedText, timestamp, true);

            originalCard.item.classList.add("caption-item-live");
            translationCard.item.classList.add("caption-item-live");

            transcriptsBox.append(originalCard.item);
            translationsBox.append(translationCard.item);
            scrollBothPanes();

            activeUtterance = {
                sessionId,
                transcriptEl: originalCard.item,
                translationEl: translationCard.item,
                transcriptBodyEl: originalCard.body,
                translationBodyEl: translationCard.body,
                transcriptBadgeEl: originalCard.langBadge,
                translationBadgeEl: translationCard.langBadge,
                text: result.transcript.trim(),
                sourceLanguage: effectiveSource,
                targetLanguage: effectiveTarget,
                retranslateSeq: 0,
                finalizeTimerId: null,
                finalized: false
            };
        } else {
            if (activeUtterance.finalizeTimerId !== null) {
                window.clearTimeout(activeUtterance.finalizeTimerId);
                activeUtterance.finalizeTimerId = null;
            }
            const mergedText = mergeSentenceText(activeUtterance.text, result.transcript, effectiveSource);
            activeUtterance.text = mergedText;
            activeUtterance.sourceLanguage = effectiveSource;
            activeUtterance.transcriptBodyEl.textContent = mergedText;
            activeUtterance.transcriptBadgeEl.textContent = effectiveSource;
            scrollBothPanes();
            void retranslateActiveUtterance(activeUtterance);
        }

        if (isSentenceComplete(activeUtterance.text, effectiveSource)) {
            finalizeActiveUtterance();
        } else {
            const utteranceRef = activeUtterance;
            utteranceRef.finalizeTimerId = window.setTimeout(() => {
                if (activeUtterance === utteranceRef) {
                    finalizeActiveUtterance();
                }
            }, SENTENCE_FINALIZE_IDLE_MS);
        }
    }

    function syncPaneScroll(sourcePane, targetPane) {
        sourcePane?.addEventListener("scroll", () => {
            if (isSyncingScroll || !targetPane) return;
            const sourceMax = sourcePane.scrollHeight - sourcePane.clientHeight;
            const targetMax = targetPane.scrollHeight - targetPane.clientHeight;
            if (sourceMax <= 0 || targetMax <= 0) return;
            isSyncingScroll = true;
            targetPane.scrollTop = (sourcePane.scrollTop / sourceMax) * targetMax;
            window.requestAnimationFrame(() => {
                isSyncingScroll = false;
            });
        });
    }

    syncPaneScroll(transcriptsBox, translationsBox);
    syncPaneScroll(translationsBox, transcriptsBox);

    function flushOrderedResults() {
        while (pendingResults.has(nextRenderSeq)) {
            const payload = pendingResults.get(nextRenderSeq);
            pendingResults.delete(nextRenderSeq);
            nextRenderSeq += 1;
            if (payload && !payload.empty && payload.transcript) {
                renderCaption(payload, activeSessionId);
                if (isListening && !payload.translationError) setStatus(listeningStatusText());
            }
        }
    }

    function listeningStatusText() {
        if (activeMode === "meeting") {
            return remoteTracks.size > 0
                ? "Translating meeting call audio…"
                : "Listening to meeting call audio (waiting for participants to speak)…";
        }
        if (activeMode === "device") {
            return "Listening to selected audio input device…";
        }
        return "Listening to browser tab / screen audio…";
    }

    async function processUploadItem(item) {
        const { seq, sessionId, blob, chunkName } = item;
        let resultPayload = null;
        try {
            const formData = new FormData();
            formData.append("audio", blob, chunkName);
            formData.append("sourceLanguage", sourceSelect?.value || "auto");
            formData.append("targetLanguage", targetSelect?.value || "en");
            if (roomId) formData.append("roomId", roomId);
            formData.append("postToChat", "false");

            const response = await window.apiRequest("/api/audio-translations", {
                method: "POST",
                body: formData
            });
            if (sessionId !== activeSessionId) return;
            if (!response.ok) {
                setStatus(await window.readProblem(response), true);
            } else {
                resultPayload = await response.json();
            }
        } catch (exception) {
            if (sessionId === activeSessionId) {
                setStatus(exception.message || "Audio transcription failed.", true);
            }
        } finally {
            if (sessionId === activeSessionId) {
                pendingResults.set(seq, resultPayload);
                flushOrderedResults();
            }
        }
    }

    function pumpUploadQueue() {
        while (inFlightCount < MAX_IN_FLIGHT && uploadQueue.length > 0) {
            const nextItem = uploadQueue.shift();
            inFlightCount += 1;
            void processUploadItem(nextItem).finally(() => {
                inFlightCount = Math.max(0, inFlightCount - 1);
                pumpUploadQueue();
            });
        }
    }

    function enqueueChunk(blob) {
        if (!blob || blob.size === 0 || !isListening) return;
        if (uploadQueue.length >= MAX_QUEUED_CHUNKS) {
            const dropped = uploadQueue.shift();
            if (dropped) {
                pendingResults.set(dropped.seq, null);
                flushOrderedResults();
            }
        }
        uploadQueue.push({
            seq: ++nextChunkSeq,
            sessionId: activeSessionId,
            blob,
            chunkName: filenameForMimeType(blob.type || mimeType)
        });
        pumpUploadQueue();
    }

    function recordNextSegment() {
        if (!isListening || !audioStream) return;

        const chunks = [];
        let recorder;
        try {
            recorder = createRecorder(audioStream, mimeType);
        } catch (exception) {
            stopCapture(exception.message || "Could not start audio recorder.", true);
            return;
        }
        activeRecorder = recorder;
        segmentStartedAt = Date.now();
        lastSpeechAt = segmentStartedAt;
        hasSpeechInSegment = !analyserNode;

        recorder.ondataavailable = event => {
            if (event.data && event.data.size > 0) chunks.push(event.data);
        };

        recorder.onerror = event => {
            stopCapture(event.error?.message || "Audio recording failed.", true);
        };

        recorder.onstop = () => {
            if (activeRecorder === recorder) activeRecorder = null;
            if (!isListening) return;
            const hadSpeech = hasSpeechInSegment;
            recordNextSegment();
            if (hadSpeech && chunks.length > 0) {
                const blobType = chunks[0].type || mimeType || "audio/webm";
                enqueueChunk(new Blob(chunks, { type: blobType }));
            }
        };

        recorder.start();
    }

    function resetUploadPipeline() {
        activeSessionId += 1;
        uploadQueue = [];
        pendingResults.clear();
        nextChunkSeq = 0;
        nextRenderSeq = 1;
        inFlightCount = 0;
    }

    function stopCapture(message = "Live audio translation stopped.", isError = false) {
        isListening = false;
        finalizeActiveUtterance();
        resetUploadPipeline();
        if (activeRecorder && activeRecorder.state === "recording") {
            try {
                activeRecorder.stop();
            } catch {
                // Ignore stop errors during teardown
            }
        }
        activeRecorder = null;
        if (rmsIntervalId !== null) {
            window.clearInterval(rmsIntervalId);
            rmsIntervalId = null;
        }
        meetingConnectedSources.forEach(source => {
            try {
                source.disconnect();
            } catch {
                // Ignore disconnect errors
            }
        });
        meetingConnectedSources.clear();
        meetingDestinationNode = null;
        analyserNode = null;
        if (audioContext) {
            void audioContext.close().catch(() => {});
            audioContext = null;
        }
        if (displayStream) {
            displayStream.getTracks().forEach(track => track.stop());
            displayStream = null;
        }
        audioStream = null;
        updateButtonUi(false);
        if (message) setStatus(message, isError);
    }

    async function startMeetingCapture() {
        if (!isInCall) {
            setStatus("Join the video call first, or switch audio source to 'Audio device / loopback' or 'Browser tab / screen audio'.", true);
            return;
        }
        const AudioCtx = window.AudioContext || window.webkitAudioContext;
        if (!AudioCtx) {
            setStatus("Web Audio API is unavailable in this browser.", true);
            return;
        }

        resetUploadPipeline();
        audioContext = new AudioCtx();
        if (audioContext.state === "suspended") {
            await audioContext.resume().catch(() => {});
        }
        analyserNode = audioContext.createAnalyser();
        analyserNode.fftSize = 1024;
        meetingDestinationNode = audioContext.createMediaStreamDestination();

        audioStream = meetingDestinationNode.stream;
        mimeType = pickSupportedMimeType();
        activeMode = "meeting";
        isListening = true;

        remoteTracks.forEach((entry, trackId) => connectRemoteTrackToMeetingGraph(trackId, entry));
        startVadMonitor(true);
        updateButtonUi(true);
        setStatus(listeningStatusText());
        recordNextSegment();
    }

    async function startDeviceCapture() {
        if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
            setStatus("Your browser does not support audio device capture.", true);
            return;
        }
        toggleButton.disabled = true;
        setStatus("Connecting to selected audio input device…");
        try {
            const selectedDeviceId = deviceSelect?.value;
            const audioConstraints = {
                echoCancellation: false,
                noiseSuppression: false,
                autoGainControl: false
            };
            if (selectedDeviceId) {
                audioConstraints.deviceId = { exact: selectedDeviceId };
            }
            const stream = await navigator.mediaDevices.getUserMedia({ audio: audioConstraints });
            await refreshAudioDevices();

            resetUploadPipeline();
            displayStream = stream;
            audioStream = stream;
            mimeType = pickSupportedMimeType();
            activeMode = "device";
            isListening = true;

            stream.getTracks().forEach(track => {
                track.addEventListener("ended", () => {
                    if (isListening) stopCapture("Audio device disconnected.");
                });
            });

            const AudioCtx = window.AudioContext || window.webkitAudioContext;
            if (AudioCtx) {
                audioContext = new AudioCtx();
                if (audioContext.state === "suspended") {
                    await audioContext.resume().catch(() => {});
                }
                const source = audioContext.createMediaStreamSource(stream);
                analyserNode = audioContext.createAnalyser();
                analyserNode.fftSize = 1024;
                source.connect(analyserNode);
            }
            startVadMonitor(Boolean(analyserNode));
            updateButtonUi(true);
            setStatus(listeningStatusText());
            recordNextSegment();
        } catch (exception) {
            if (exception.name === "NotAllowedError" || exception.name === "AbortError") {
                setStatus("Audio device permission was denied.", true);
            } else {
                setStatus(exception.message || "Could not capture audio input device.", true);
            }
        } finally {
            toggleButton.disabled = false;
        }
    }

    async function startDisplayCapture() {
        if (!navigator.mediaDevices?.getDisplayMedia || typeof MediaRecorder === "undefined") {
            setStatus("Your browser does not support tab/screen audio capture.", true);
            return;
        }
        toggleButton.disabled = true;
        setStatus("Choose a tab or screen and check 'Share audio'…");
        try {
            const stream = await navigator.mediaDevices.getDisplayMedia({
                video: true,
                audio: true
            });
            const audioTracks = stream.getAudioTracks();
            if (audioTracks.length === 0) {
                stream.getTracks().forEach(track => track.stop());
                setStatus("No system/tab audio detected. Select a browser tab or screen and check 'Share audio'.", true);
                return;
            }

            resetUploadPipeline();
            displayStream = stream;
            audioStream = new MediaStream(audioTracks);
            mimeType = pickSupportedMimeType();
            activeMode = "display";
            isListening = true;

            stream.getTracks().forEach(track => {
                track.addEventListener("ended", () => {
                    if (isListening) stopCapture("Tab/screen audio capture stopped.");
                });
            });

            const AudioCtx = window.AudioContext || window.webkitAudioContext;
            if (AudioCtx) {
                audioContext = new AudioCtx();
                if (audioContext.state === "suspended") {
                    await audioContext.resume().catch(() => {});
                }
                const source = audioContext.createMediaStreamSource(audioStream);
                analyserNode = audioContext.createAnalyser();
                analyserNode.fftSize = 1024;
                source.connect(analyserNode);
            }
            startVadMonitor(Boolean(analyserNode));
            updateButtonUi(true);
            setStatus(listeningStatusText());
            recordNextSegment();
        } catch (exception) {
            if (exception.name === "NotAllowedError" || exception.name === "AbortError") {
                setStatus("Tab/screen audio capture was cancelled.");
            } else {
                setStatus(exception.message || "Could not capture tab/screen audio.", true);
            }
        } finally {
            toggleButton.disabled = false;
        }
    }

    async function startCapture() {
        const mode = modeSelect?.value || "meeting";
        if (mode === "meeting") {
            await startMeetingCapture();
        } else if (mode === "device") {
            await startDeviceCapture();
        } else {
            await startDisplayCapture();
        }
    }

    modeSelect?.addEventListener("change", () => {
        const nextMode = modeSelect.value;
        deviceSelect?.classList.toggle("hidden", nextMode !== "device");
        if (nextMode === "device") {
            void refreshAudioDevices();
        }
        if (isListening && nextMode !== activeMode) {
            stopCapture("Audio source changed. Click 'Start live translation' to listen.");
        }
    });

    deviceSelect?.addEventListener("change", () => {
        if (isListening && activeMode === "device") {
            stopCapture("");
            void startDeviceCapture();
        }
    });

    navigator.mediaDevices?.addEventListener?.("devicechange", () => {
        if (modeSelect?.value === "device") {
            void refreshAudioDevices();
        }
    });

    root.addEventListener("livekit:connected", () => {
        isInCall = true;
        if ((modeSelect?.value || "meeting") === "meeting" && autoListenCheckbox?.checked && !isListening) {
            void startMeetingCapture();
        }
    });

    root.addEventListener("livekit:disconnected", () => {
        isInCall = false;
        remoteTracks.clear();
        if (isListening && activeMode === "meeting") {
            stopCapture("Meeting call ended.");
        }
    });

    root.addEventListener("livekit:remote-audio-added", event => {
        const { trackId, mediaStreamTrack, participantIdentity, participantName } = event.detail || {};
        if (!trackId || !mediaStreamTrack) return;
        const entry = { mediaStreamTrack, participantIdentity, participantName };
        remoteTracks.set(trackId, entry);
        connectRemoteTrackToMeetingGraph(trackId, entry);
        if (isListening && activeMode === "meeting") {
            setStatus(listeningStatusText());
        }
    });

    root.addEventListener("livekit:remote-audio-removed", event => {
        const { trackId } = event.detail || {};
        if (!trackId) return;
        remoteTracks.delete(trackId);
        disconnectRemoteTrackFromMeetingGraph(trackId);
        if (isListening && activeMode === "meeting") {
            setStatus(listeningStatusText());
        }
    });

    root.addEventListener("livekit:participant-disconnected", event => {
        const { participantIdentity } = event.detail || {};
        if (!participantIdentity) return;
        for (const [trackId, entry] of remoteTracks.entries()) {
            if (entry.participantIdentity === participantIdentity) {
                remoteTracks.delete(trackId);
                disconnectRemoteTrackFromMeetingGraph(trackId);
            }
        }
        if (isListening && activeMode === "meeting") {
            setStatus(listeningStatusText());
        }
    });

    toggleButton.addEventListener("click", () => {
        if (isListening) stopCapture();
        else void startCapture();
    });

    clearButton?.addEventListener("click", () => {
        if (activeUtterance?.finalizeTimerId !== null && activeUtterance?.finalizeTimerId !== undefined) {
            window.clearTimeout(activeUtterance.finalizeTimerId);
        }
        activeUtterance = null;
        if (transcriptsBox) {
            transcriptsBox.innerHTML = '<div id="empty-transcripts" class="py-8 text-center text-xs text-slate-400">Recognized speech will appear here.</div>';
        }
        if (translationsBox) {
            translationsBox.innerHTML = '<div id="empty-translations" class="py-8 text-center text-xs text-slate-400">Translated text will appear here.</div>';
        }
    });

    window.addEventListener("beforeunload", () => {
        if (isListening) stopCapture("");
    });
}
