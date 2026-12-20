// Side panel. Any <a data-panel href="..."> opens its page in the panel instead of navigating.
// The server returns just the panel content when the X-Panel header is set.
// Scripts can listen for "panel:loaded" to set up what was loaded.
// A <time-range-input> inside the panel reloads the panel with the new range.
(() => {
    const panel = document.getElementById('side-panel');
    const content = document.getElementById('side-panel-content');
    let activeLink = null;
    let url = null;
    let request = null;

    async function load(href) {
        request?.abort();
        const current = request = new AbortController();
        url = href;
        panel.setAttribute('aria-busy', 'true');
        try {
            const response = await fetch(href, {headers: {'X-Panel': 'true'}, signal: current.signal});
            if (response.redirected) {
                location.reload(); // The session expired, so let the server show the login page.
                return;
            }
            if (!response.ok) {
                throw new Error('HTTP ' + response.status);
            }
            content.innerHTML = await response.text();
            content.dispatchEvent(new CustomEvent('panel:loaded', {bubbles: true}));
        } catch (e) {
            if (e.name === 'AbortError') {
                return;
            }
            content.textContent = 'Could not load this. Please try again.';
        }
        panel.removeAttribute('aria-busy');
    }

    async function open(link) {
        activeLink?.removeAttribute('aria-current');
        activeLink = link;
        link.setAttribute('aria-current', 'true');
        panel.hidden = false;
        await load(link.href);
        if (activeLink === link) {
            panel.scrollTop = 0;
            panel.focus();
        }
    }

    function close() {
        request?.abort();
        panel.hidden = true;
        content.replaceChildren();
        activeLink?.removeAttribute('aria-current');
        activeLink?.focus();
        activeLink = null;
    }

    document.addEventListener('click', event => {
        const link = event.target.closest('a[data-panel]');
        // Leave "open in new tab" clicks to the browser.
        if (link && event.button === 0 && !event.metaKey && !event.ctrlKey && !event.shiftKey) {
            event.preventDefault();
            open(link);
        }
    });
    content.addEventListener('range-change', event => {
        event.preventDefault();
        load(TimeRangeInput.applyTo(url, event.detail));
    });
    document.getElementById('side-panel-close').addEventListener('click', close);
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape' && !panel.hidden) {
            close();
        }
    });
})();
