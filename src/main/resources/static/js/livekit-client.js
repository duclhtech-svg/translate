import { closeFullscreen } from "./fullscreen.js";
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
    let microphoneEnabled = false;
    let cameraEnabled = false;
    let screenShareEnabled = false;
    let screenShareTileId = 0;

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
        if (room) await room.disconnect();
        room = undefined;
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
            updateControlLabels();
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

    microphoneButton.addEventListener("click", () => toggleDevice("audio"));
    cameraButton.addEventListener("click", () => toggleDevice("video"));
    screenShareButton.addEventListener("click", toggleScreenShare);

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
                updateControlLabels();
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
        } catch (exception) {
            showCallMessage(exception.message);
            joinButton.disabled = false;
            if (room) await room.disconnect();
            room = undefined;
        }
    });

    leaveButton.addEventListener("click", disconnectCall);
    window.linguaCall = { disconnect: disconnectCall };
}
