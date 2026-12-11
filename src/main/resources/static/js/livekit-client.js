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

    function resolveLiveKitUrl(configuredUrl) {
        const match = window.location.hostname.match(/^(.+)-8080\.(.+)$/);
        return match
            ? `wss://${match[1]}-7880.${match[2]}`
            : configuredUrl;
    }

    function attachTrack(track, participant, local = false) {
        const source = track.source || (track.kind === Track.Kind.Audio ? Track.Source.Microphone : Track.Source.Camera);
        if (local && source === Track.Source.ScreenShareAudio) return;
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
        if (track.kind === Track.Kind.Video) {
            const element = track.attach();
            element.autoplay = true;
            element.playsInline = true;
            tile.prepend(element);
        } else {
            const element = track.attach();
            element.autoplay = true;
            element.muted = local;
            element.dataset.audioIdentity = participant.identity;
            tile.append(element);
            element.hidden = true;
        }
        if (local) tile.classList.add("local-video");
        grid.append(tile);
    }

    function detachParticipant(participant) {
        participant.trackPublications?.forEach(publication => {
            publication.track?.detach().forEach(element => element.remove());
        });
        grid.querySelectorAll(`[data-identity="${CSS.escape(participant.identity)}"]`).forEach(tile => {
            tile.querySelectorAll("video, audio").forEach(element => element.remove());
            tile.remove();
        });
    }

    function detachTrack(participant, source, track) {
        track?.detach().forEach(element => element.remove());
        const selector = `[data-identity="${CSS.escape(participant.identity)}"][data-source="${CSS.escape(source)}"]`;
        const tile = grid.querySelector(selector);
        tile?.querySelectorAll("video, audio").forEach(element => element.remove());
        tile?.remove();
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

    function emitCallEvent(name, detail = {}) {
        app.dispatchEvent(new CustomEvent(name, { detail }));
    }

    function notifyRemoteAudioSubscribed(track, participant) {
        if (track && track.kind === Track.Kind.Audio && track.mediaStreamTrack) {
            emitCallEvent("livekit:remote-audio-added", {
                trackId: track.sid || track.mediaStreamTrack.id,
                mediaStreamTrack: track.mediaStreamTrack,
                participantIdentity: participant.identity,
                participantName: participant.name || participant.identity
            });
        }
    }

    function resetCallUi(message, roomToClean = room) {
        if (room === roomToClean) room = undefined;
        if (roomToClean) {
            detachParticipant(roomToClean.localParticipant);
            roomToClean.remoteParticipants.forEach(detachParticipant);
        }
        emitCallEvent("livekit:disconnected");
        grid.replaceChildren();
        grid.innerHTML = '<div class="video-placeholder"><span class="grid h-12 w-12 place-items-center rounded-2xl bg-slate-800 text-slate-400"><i data-lucide="users" class="h-5 w-5"></i></span><p class="mt-3 text-sm font-medium text-slate-300">Your call is ready</p><p class="mt-1 text-xs text-slate-500">Join to connect with this room.</p></div>';
        controls.classList.add("hidden");
        leaveButton.classList.add("hidden");
        joinButton.classList.remove("hidden");
        joinButton.disabled = false;
        microphoneEnabled = false;
        cameraEnabled = false;
        screenShareEnabled = false;
        updateControlLabels();
        if (message) showCallMessage(message);
        else error.classList.add("hidden");
        window.lucide?.createIcons();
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
            const publication = enabled
                ? await room.localParticipant.setScreenShareEnabled(true, { audio: true, systemAudio: "include" })
                : await room.localParticipant.setScreenShareEnabled(false);
            if (publication?.track) attachTrack(publication.track, room.localParticipant, true);
            if (!enabled) {
                detachTrack(room.localParticipant, Track.Source.ScreenShare);
                detachTrack(room.localParticipant, Track.Source.ScreenShareAudio);
            }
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
            const activeRoom = room;
            room.on(RoomEvent.TrackSubscribed, (track, publication, participant) => {
                attachTrack(track, participant);
                notifyRemoteAudioSubscribed(track, participant);
            });
            room.on(RoomEvent.TrackUnsubscribed, (track, publication, participant) => {
                detachTrack(participant,
                    track.source || (track.kind === Track.Kind.Audio ? Track.Source.Microphone : Track.Source.Camera), track);
                if (track.kind === Track.Kind.Audio) {
                    emitCallEvent("livekit:remote-audio-removed", {
                        trackId: track.sid || track.mediaStreamTrack?.id
                    });
                }
            });
            activeRoom.on(RoomEvent.LocalTrackPublished, publication => {
                if (publication.track) attachTrack(publication.track, activeRoom.localParticipant, true);
            });
            activeRoom.on(RoomEvent.LocalTrackUnpublished, publication => {
                const source = publication.track?.source || publication.source;
                if (source) detachTrack(activeRoom.localParticipant, source, publication.track);
                if (source === Track.Source.Microphone) microphoneEnabled = false;
                if (source === Track.Source.Camera) cameraEnabled = false;
                if (source === Track.Source.ScreenShare) {
                    screenShareEnabled = false;
                    detachTrack(activeRoom.localParticipant, Track.Source.ScreenShareAudio);
                }
                updateControlLabels();
            });
            room.on(RoomEvent.ParticipantDisconnected, participant => {
                detachParticipant(participant);
                emitCallEvent("livekit:participant-disconnected", {
                    participantIdentity: participant.identity
                });
            });
            room.on(RoomEvent.Reconnecting, () => {
                if (room === activeRoom) showCallMessage("Reconnecting to the video call…");
            });
            room.on(RoomEvent.Reconnected, () => {
                if (room !== activeRoom) return;
                showCallMessage("Video call reconnected.");
                window.setTimeout(() => {
                    if (room === activeRoom && error.textContent === "Video call reconnected.") {
                        error.classList.add("hidden");
                    }
                }, 2500);
            });
            room.on(RoomEvent.Disconnected, () => {
                if (room === activeRoom) resetCallUi("Video call disconnected.", activeRoom);
            });
            await room.connect(resolveLiveKitUrl(credentials.serverUrl), credentials.token);
            emitCallEvent("livekit:connected", { roomName: app.dataset.roomId });
            room.remoteParticipants.forEach(participant => {
                participant.trackPublications.forEach(publication => {
                    if (publication.track) notifyRemoteAudioSubscribed(publication.track, participant);
                });
            });
            const unavailableDevices = await publishAvailableMedia();
            if (unavailableDevices.length) {
                showCallMessage(`Connected without ${unavailableDevices.join(" and ")}. You can still use the call controls or share your screen.`);
            }
            joinButton.classList.add("hidden");
            leaveButton.classList.remove("hidden");
            controls.classList.remove("hidden");
        } catch (exception) {
            const failedRoom = room;
            room = undefined;
            if (failedRoom) {
                try {
                    await failedRoom.disconnect();
                } catch (disconnectException) {
                    console.warn("Could not disconnect the failed LiveKit room cleanly.", disconnectException);
                }
            }
            resetCallUi(exception.message, failedRoom);
        }
    });

    leaveButton.addEventListener("click", async () => {
        const activeRoom = room;
        room = undefined;
        if (activeRoom) {
            try {
                await activeRoom.disconnect();
            } catch (exception) {
                resetCallUi(`Could not cleanly disconnect from the video call: ${exception.message}`, activeRoom);
                return;
            }
        }
        resetCallUi("You left the video call.", activeRoom);
    });
}
