const roomsStatus = document.querySelector("#rooms-status");

async function joinRoom(roomId) {
    const response = await window.apiRequest(`/api/rooms/${encodeURIComponent(roomId)}/join`, { method: "POST" });
    if (!response.ok) throw new Error(await window.readProblem(response));
    window.location.assign(`/rooms/${encodeURIComponent(roomId)}`);
}

document.querySelector("#create-room-form")?.addEventListener("submit", async event => {
    event.preventDefault();
    const form = event.currentTarget;
    const button = form.querySelector('button[type="submit"]');
    button.disabled = true;
    roomsStatus.textContent = "Creating room…";
    try {
        const formData = new FormData(form);
        const languageA = formData.get("languageA")?.toString();
        const languageB = formData.get("languageB")?.toString();
        if (languageA === languageB) throw new Error("Choose two different room languages.");
        const response = await window.apiRequest("/api/rooms", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                name: formData.get("name"),
                languageA,
                languageB
            })
        });
        if (!response.ok) throw new Error(await window.readProblem(response));
        const room = await response.json();
        window.location.assign(`/rooms/${encodeURIComponent(room.id)}`);
    } catch (error) {
        roomsStatus.textContent = error.message || "Could not create room.";
        button.disabled = false;
    }
});

document.querySelector("#swap-room-languages")?.addEventListener("click", () => {
    const languageA = document.querySelector("#new-room-language-a");
    const languageB = document.querySelector("#new-room-language-b");
    [languageA.value, languageB.value] = [languageB.value, languageA.value];
});

document.querySelector("#join-room-form")?.addEventListener("submit", async event => {
    event.preventDefault();
    const roomId = new FormData(event.currentTarget).get("roomId")?.toString().trim();
    if (!roomId) return;
    const button = event.currentTarget.querySelector('button[type="submit"]');
    button.disabled = true;
    roomsStatus.textContent = "Joining room…";
    try {
        await joinRoom(roomId);
    } catch (error) {
        roomsStatus.textContent = error.message || "Could not join this room.";
        button.disabled = false;
    }
});

document.querySelectorAll(".join-room-button").forEach(button => {
    button.addEventListener("click", async () => {
        button.disabled = true;
        try {
            await joinRoom(button.dataset.joinId);
        } catch (error) {
            roomsStatus.textContent = error.message || "Could not join this room.";
            button.disabled = false;
        }
    });
});

document.querySelectorAll(".copy-room-id").forEach(button => {
    button.addEventListener("click", async () => {
        try {
            await navigator.clipboard.writeText(button.dataset.copyId);
            window.showToast("Room ID copied");
        } catch {
            roomsStatus.textContent = "Clipboard access is unavailable. Select the room ID to copy it.";
        }
    });
});

document.querySelector("#room-search")?.addEventListener("input", event => {
    const query = event.currentTarget.value.trim().toLowerCase();
    document.querySelectorAll("[data-room-card]").forEach(card => {
        card.classList.toggle("hidden", !card.dataset.roomName.includes(query));
    });
});
