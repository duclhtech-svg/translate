document.querySelector("#create-room-form")?.addEventListener("submit", async (event) => {
    event.preventDefault();
    const form = event.currentTarget;
    const response = await window.apiRequest("/api/rooms", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name: new FormData(form).get("name") })
    });
    if (!response.ok) {
        alert(await window.readProblem(response));
        return;
    }
    const room = await response.json();
    window.location.assign(`/rooms/${room.id}`);
});

async function loadDiscoverableRooms() {
    const list = document.querySelector("#discover-rooms");
    if (!list) return;
    const response = await window.apiRequest("/api/rooms/discover");
    if (!response.ok) {
        list.textContent = await window.readProblem(response);
        return;
    }
    const joined = new Set([...document.querySelectorAll("[data-room-id]")].map(element => element.dataset.roomId));
    const rooms = await response.json();
    const available = rooms.filter(room => !joined.has(room.id));
    if (!available.length) {
        list.textContent = "No other rooms are available.";
        return;
    }
    available.forEach(room => {
        const row = document.createElement("div");
        row.className = "list-group-item d-flex justify-content-between align-items-center";
        const name = document.createElement("span");
        name.textContent = `${room.name} · ${room.memberCount} members`;
        const join = document.createElement("button");
        join.className = "btn btn-sm btn-outline-primary";
        join.textContent = "Join";
        join.addEventListener("click", async () => {
            const joinedResponse = await window.apiRequest(`/api/rooms/${encodeURIComponent(room.id)}/join`, { method: "POST" });
            if (!joinedResponse.ok) {
                alert(await window.readProblem(joinedResponse));
                return;
            }
            window.location.assign(`/rooms/${room.id}`);
        });
        row.append(name, join);
        list.append(row);
    });
}

loadDiscoverableRooms().catch(error => {
    const list = document.querySelector("#discover-rooms");
    if (list) list.textContent = error.message;
});
