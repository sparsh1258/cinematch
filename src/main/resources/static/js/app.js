// Small progressive enhancements. Every page works without JavaScript; this only makes it nicer.
document.addEventListener('DOMContentLoaded', () => {

    // 1. Row arrows: scroll a row by roughly one screen width.
    document.querySelectorAll('.row-scroller').forEach(scroller => {
        const track = scroller.querySelector('.row-track');
        const prev = scroller.querySelector('.scroll-btn.prev');
        const next = scroller.querySelector('.scroll-btn.next');
        if (!track || !prev || !next) return;
        const update = () => {
            prev.hidden = track.scrollLeft < 8;
            next.hidden = track.scrollLeft + track.clientWidth >= track.scrollWidth - 8;
        };
        prev.addEventListener('click', () => track.scrollBy({ left: -track.clientWidth * 0.85, behavior: 'smooth' }));
        next.addEventListener('click', () => track.scrollBy({ left: track.clientWidth * 0.85, behavior: 'smooth' }));
        track.addEventListener('scroll', update, { passive: true });
        window.addEventListener('resize', update);
        update();
    });

    // 2. Star rating: preview the rating while hovering.
    document.querySelectorAll('form.stars').forEach(form => {
        const stars = Array.from(form.querySelectorAll('.star'));
        stars.forEach((star, i) => {
            star.addEventListener('mouseenter', () => stars.forEach((s, j) => s.classList.toggle('preview', j <= i)));
        });
        form.addEventListener('mouseleave', () => stars.forEach(s => s.classList.remove('preview')));
    });

    // 3. Onboarding: count picked movies and enable the button once the minimum is reached.
    const picker = document.querySelector('form[data-min-picks]');
    if (picker) {
        const parsed = Number(picker.dataset.minPicks);
        const min = Number.isFinite(parsed) ? parsed : 3; // 0 is valid (editing genres later)
        const submit = picker.querySelector('button[type="submit"]');
        const counter = picker.querySelector('[data-pick-count]');
        const refresh = () => {
            const n = picker.querySelectorAll('input[name="movieIds"]:checked').length;
            if (counter) counter.textContent = String(n);
            if (submit) {
                submit.disabled = n < min;
                submit.title = n < min ? `Pick ${min - n} more` : '';
            }
        };
        picker.addEventListener('change', refresh);
        refresh();
    }

    // 4. Long-running forms (evaluation, retraining): show progress and prevent double submits.
    document.querySelectorAll('form[data-busy]').forEach(form => {
        form.addEventListener('submit', () => {
            const button = form.querySelector('button[type="submit"]');
            if (button) {
                setTimeout(() => { button.disabled = true; button.textContent = form.dataset.busy; }, 0);
            }
        });
    });
});
