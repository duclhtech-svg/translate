const fallbackClass = "fullscreen-fallback";

function isActive(target) {
    return document.fullscreenElement === target || target.classList.contains(fallbackClass);
}

function updateButtons() {
    document.querySelectorAll("[data-fullscreen-target]").forEach(button => {
        const target = document.getElementById(button.dataset.fullscreenTarget);
        const active = Boolean(target && isActive(target));
        button.disabled = !target;
        button.setAttribute("aria-pressed", String(active));
        const label = active ? button.dataset.exitLabel : button.dataset.expandLabel;
        button.setAttribute("aria-label", label);
        button.title = label;
        const text = button.querySelector("[data-fullscreen-label]");
        if (text) text.textContent = active
            ? button.dataset.exitText || "Exit fullscreen"
            : button.dataset.fullscreenText || "Expand";
        const iconSlot = button.querySelector("[data-fullscreen-icon-slot]");
        if (iconSlot) {
            iconSlot.innerHTML = `<i data-lucide="${active ? "minimize-2" : "maximize-2"}" class="h-4 w-4"></i>`;
        }
    });
    document.body.classList.toggle("has-fullscreen-fallback", Boolean(document.querySelector(`.${fallbackClass}`)));
    window.lucide?.createIcons();
}

// Keep native fullscreen and the viewport fallback in sync, including Escape exits.
async function toggleFullscreen(target) {
    if (isActive(target)) {
        if (target.classList.contains(fallbackClass)) {
            target.classList.remove(fallbackClass);
        } else if (document.fullscreenElement === target) {
            await document.exitFullscreen();
        }
        updateButtons();
        return;
    }

    document.querySelectorAll(`.${fallbackClass}`).forEach(element => element.classList.remove(fallbackClass));
    if (document.fullscreenElement && document.fullscreenElement !== target) {
        await document.exitFullscreen();
    }
    try {
        await target.requestFullscreen();
    } catch {
        target.classList.add(fallbackClass);
    }
    updateButtons();
}

export async function closeFullscreen(target) {
    if (target.classList.contains(fallbackClass)) target.classList.remove(fallbackClass);
    if (document.fullscreenElement === target) await document.exitFullscreen();
    updateButtons();
}

document.addEventListener("click", event => {
    const button = event.target.closest("[data-fullscreen-target]");
    if (!button) return;
    const target = document.getElementById(button.dataset.fullscreenTarget);
    if (target) {
        void toggleFullscreen(target).catch(error => {
            document.dispatchEvent(new CustomEvent("lingua:fullscreen-error", {
                detail: { targetId: target.id, message: error.message || "Could not change fullscreen mode." }
            }));
        });
    }
});

document.addEventListener("fullscreenchange", updateButtons);
document.addEventListener("keydown", event => {
    if (event.key !== "Escape" || document.fullscreenElement) return;
    document.querySelectorAll(`.${fallbackClass}`).forEach(element => element.classList.remove(fallbackClass));
    updateButtons();
});

updateButtons();
