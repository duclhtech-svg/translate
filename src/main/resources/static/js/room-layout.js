const workspace = document.querySelector("#chat-app");
const resizer = document.querySelector("#room-resizer");

if (workspace && resizer) {
    const minCallRatio = 20;
    const maxCallRatio = 80;
    let callRatio = 58;
    let activePointerId;

    function setCallRatio(value) {
        callRatio = Math.min(maxCallRatio, Math.max(minCallRatio, Math.round(value)));
        workspace.style.setProperty("--room-call-ratio", `${callRatio}fr`);
        workspace.style.setProperty("--room-chat-ratio", `${100 - callRatio}fr`);
        resizer.setAttribute("aria-valuenow", String(callRatio));
        resizer.setAttribute("aria-valuetext", `${callRatio}% call, ${100 - callRatio}% conversation`);
    }

    function setRatioFromPointer(clientX) {
        const bounds = workspace.getBoundingClientRect();
        const style = window.getComputedStyle(workspace);
        const borderLeft = Number.parseFloat(style.borderLeftWidth) || 0;
        const paddingLeft = Number.parseFloat(style.paddingLeft) || 0;
        const paddingRight = Number.parseFloat(style.paddingRight) || 0;
        const contentLeft = bounds.left + borderLeft + paddingLeft;
        const contentWidth = workspace.clientWidth - paddingLeft - paddingRight;
        const availableWidth = contentWidth - resizer.getBoundingClientRect().width;

        if (availableWidth <= 0) return;
        setCallRatio(((clientX - contentLeft - resizer.offsetWidth / 2) / availableWidth) * 100);
    }

    function stopResize(event) {
        if (activePointerId !== event.pointerId) return;
        activePointerId = undefined;
        resizer.classList.remove("is-resizing");
        document.body.classList.remove("is-resizing-panels");
        if (resizer.hasPointerCapture(event.pointerId)) resizer.releasePointerCapture(event.pointerId);
    }

    resizer.addEventListener("pointerdown", event => {
        if (event.button !== 0 || !window.matchMedia("(min-width: 1024px)").matches) return;
        activePointerId = event.pointerId;
        resizer.setPointerCapture(event.pointerId);
        resizer.classList.add("is-resizing");
        document.body.classList.add("is-resizing-panels");
        setRatioFromPointer(event.clientX);
        event.preventDefault();
    });

    resizer.addEventListener("pointermove", event => {
        if (event.pointerId === activePointerId) setRatioFromPointer(event.clientX);
    });
    resizer.addEventListener("pointerup", stopResize);
    resizer.addEventListener("pointercancel", stopResize);

    resizer.addEventListener("keydown", event => {
        let nextRatio;
        if (event.key === "ArrowLeft") nextRatio = callRatio - 2;
        else if (event.key === "ArrowRight") nextRatio = callRatio + 2;
        else if (event.key === "Home") nextRatio = minCallRatio;
        else if (event.key === "End") nextRatio = maxCallRatio;
        else return;

        event.preventDefault();
        setCallRatio(nextRatio);
    });

    setCallRatio(callRatio);
}
