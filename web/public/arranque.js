// Antes de pintar (UX-R10W-003): quien ya tiene datos en este navegador ve un esqueleto de Hoy mientras arranca la app,
// no la portada estática de index.html (styles.css, .con-datos). Archivo aparte: la CSP no deja scripts en línea
// Sin acceso a localStorage (algunos modos privados lo bloquean) se queda la portada, como sin datos
try { if (localStorage.getItem("brivel.data")) document.documentElement.classList.add("con-datos") } catch {}
