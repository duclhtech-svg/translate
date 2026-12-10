import { Room, RoomEvent, Track } from "https://cdn.jsdelivr.net/npm/livekit-client@2.9.0/dist/livekit-client.esm.mjs";

const app = document.querySelector("#chat-app");
if (app) {
    let room;
    const grid = document.querySelector("#video-grid");
    const error = document.querySelector("#call-error");
    const joinButton = document.querySelector("#join-video");
    const leaveButton = document.querySelector("#leave-video");

    function attachTrack(track, participant, local = false) {
        const tile = document.createElement("div");
        tile.className = "video-tile";
        tile.dataset.identity = participant.identity;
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
            element.dataset.audioIdentity = participant.identity;
            tile.append(element);
            element.hidden = true;
        }
        if (local) tile.classList.add("local-video");
        grid.append(tile);
    }

    function detachParticipant(participant) {
        grid.querySelector(`[data-identity="${CSS.escape(participant.identity)}"]`)?.remove();
    }

    joinButton.addEventListener("click", async () => {
        joinButton.disabled = true;
        error.classList.add("d-none");
        try {
            const response = await window.apiRequest(`/api/livekit/token?roomId=${encodeURIComponent(app.dataset.roomId)}`, { method: "POST" });
            if (!response.ok) throw new Error(await window.readProblem(response));
            const credentials = await response.json();
            room = new Room();
            room.on(RoomEvent.TrackSubscribed, (track, publication, participant) => attachTrack(track, participant));
            room.on(RoomEvent.TrackUnsubscribed, (track, publication, participant) => {
                track.detach().forEach(element => element.remove());
                detachParticipant(participant);
            });
            room.on(RoomEvent.ParticipantDisconnected, detachParticipant);
            await room.connect(credentials.serverUrl, credentials.token);
            const tracks = await room.localParticipant.createTracks({ audio: true, video: true });
            for (const track of tracks) {
                await room.localParticipant.publishTrack(track);
                attachTrack(track, room.localParticipant, true);
            }
            joinButton.classList.add("d-none");
            leaveButton.classList.remove("d-none");
        } catch (exception) {
            error.textContent = exception.message;
            error.classList.remove("d-none");
            joinButton.disabled = false;
            if (room) await room.disconnect();
            room = undefined;
        }
    });

    leaveButton.addEventListener("click", async () => {
        if (room) await room.disconnect();
        room = undefined;
        grid.replaceChildren();
        leaveButton.classList.add("d-none");
        joinButton.classList.remove("d-none");
        joinButton.disabled = false;
    });
}
