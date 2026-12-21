// Backspace goes back: it closes the side panel if it's open, otherwise follows the page's back button
// (the arrow next to its title). Ignored while typing, and on pages without a back button.
(() => {
    function isTyping(event) {
        // composedPath reaches inputs inside components such as time-range-input.
        const target = event.composedPath()[0];
        return target instanceof Element
            && (target.closest('input, textarea, select') !== null || target.isContentEditable);
    }

    document.addEventListener('keydown', event => {
        if (event.key !== 'Backspace' || event.defaultPrevented || event.repeat
            || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey || isTyping(event)) {
            return;
        }
        const panel = document.getElementById('side-panel');
        if (panel && !panel.hidden) {
            event.preventDefault();
            document.getElementById('side-panel-close').click();
            return;
        }
        const back = document.querySelector('main .title > a.icon-button');
        if (back) {
            event.preventDefault();
            back.click();
        }
    });
})();
