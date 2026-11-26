import { useEffect, useState } from 'react';

type BackendStatus = 'checking' | 'ok' | 'error';

export default function App() {
  const [status, setStatus] = useState<BackendStatus>('checking');
  const [message, setMessage] = useState('Comprobando conexión local…');

  useEffect(() => {
    let active = true;

    window.ranik.ping().then((result) => {
      if (!active) return;
      setStatus(result.ok ? 'ok' : 'error');
      setMessage(result.message);
    }).catch(() => {
      if (!active) return;
      setStatus('error');
      setMessage('Spring Boot no está disponible. Cierra y vuelve a abrir la aplicación.');
    });

    return () => {
      active = false;
    };
  }, []);

  return (
    <main className="shell">
      <section className="card" aria-labelledby="title">
        <div className="mark" aria-hidden="true">R</div>
        <p className="eyebrow">Validación de escritorio</p>
        <h1 id="title">Ranik Store</h1>
        <p className="description">
          Prueba de integración entre React, Electron y Spring Boot.
        </p>
        <output id="backend-status" className={`status ${status}`} data-status={status}>
          <span className="status-dot" aria-hidden="true" />
          {message}
        </output>
      </section>
    </main>
  );
}
