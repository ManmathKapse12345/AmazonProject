document.body.insertAdjacentHTML('afterbegin', `
  <svg class="defs" aria-hidden="true">
    <pattern id="knit" width="6" height="5" patternUnits="userSpaceOnUse">
      <path class="wool" d="M0 0h6v5H0z"/>
      <path d="M0 0l3 3.4L6 0" fill="none" stroke="#0a4634" stroke-width="1.1"/>
    </pattern>
  </svg>`);

export const scale = size => 1 - (40 - size) / 40;

export const sweater = size => `
  <path class="sleeves" d="M33 62 23 100M67 62 77 100"/>
  <path class="body" d="M31 55 42 51 50 67 58 51 69 55 73 116H27Z"/>
  <path class="stripe" d="M41 50 50 67 59 50M27 110H73"/>
  <text x="50" y="97">${size}</text>`;

/** A sweater on its own, width in rem for a size 40. */
export const drawn = (size, width) => `<svg viewBox="14 46 72 74" style="width:${width * scale(size)}rem" aria-hidden="true">
  <g class="sweater">${sweater(size)}</g></svg>`;
