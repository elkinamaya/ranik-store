import { Link } from 'react-router-dom';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Card } from '../../components/ui/Card';
import { EmptyState } from '../../components/ui/Feedback';
import { CatalogIcon, OrdersIcon, ReportsIcon } from '../../navigation/Icon';

export function HomePage() {
  return (
    <div className="home-page">
      <section className="welcome-panel" aria-labelledby="welcome-title">
        <div className="welcome-copy">
          <Badge tone="warm">UN NUEVO COMIENZO</Badge>
          <h1 id="welcome-title">Bienvenido a <span>Ranik Store</span></h1>
          <p>
            Un espacio sencillo para organizar el día a día de tu tienda de café.
            Estamos construyendo cada módulo con cuidado, para que la información
            importante esté siempre a tu alcance.
          </p>
          <Button variant="secondary" onClick={() => document.getElementById('home-sections')?.scrollIntoView({ behavior: 'smooth' })}>
            Explorar el espacio <span aria-hidden="true">↓</span>
          </Button>
        </div>
        <div className="welcome-art" aria-hidden="true">
          <div className="sun-disc" />
          <div className="coffee-bean bean-one" />
          <div className="coffee-bean bean-two" />
          <div className="coffee-bean bean-three" />
          <div className="cup-shape"><span /></div>
          <div className="coffee-ring ring-one" />
          <div className="coffee-ring ring-two" />
        </div>
      </section>

      <section className="home-intro" aria-labelledby="workspace-title">
        <div>
          <p className="section-kicker">TU TIENDA, PASO A PASO</p>
          <h2 id="workspace-title">Un espacio para trabajar con calma.</h2>
        </div>
        <p className="section-description">
          Ranik Store funciona localmente en este equipo. Las secciones se irán
          habilitando conforme se complete cada parte de la aplicación.
        </p>
      </section>

      <section className="feature-grid" id="home-sections" aria-label="Secciones de la aplicación">
        <Link className="feature-link" to="/catalog/products" aria-label="Abrir catálogo de productos">
        <Card className="feature-card">
          <div className="feature-icon icon-catalog"><CatalogIcon size={19} /></div>
          <Badge tone="success">DISPONIBLE</Badge>
          <h3>Catálogo</h3>
          <p>Administra los productos y sus categorías.</p>
        </Card>
        </Link>
        <Card className="feature-card">
          <div className="feature-icon icon-orders"><OrdersIcon size={19} /></div>
          <Badge tone="neutral">PRÓXIMAMENTE</Badge>
          <h3>Pedidos</h3>
          <p>Una vista clara del trabajo pendiente y de cada entrega.</p>
        </Card>
        <Card className="feature-card">
          <div className="feature-icon icon-reports"><ReportsIcon size={19} /></div>
          <Badge tone="neutral">PRÓXIMAMENTE</Badge>
          <h3>Dashboard</h3>
          <p>Información de la tienda presentada de forma útil y sencilla.</p>
        </Card>
      </section>

      <section className="local-note" id="local-workspace" aria-label="Información local">
        <div className="local-note-mark" aria-hidden="true">R</div>
        <div>
          <h2>Tu información permanece en este equipo</h2>
          <p>La aplicación se comunica con un servicio local para trabajar sin depender de una plataforma en la nube.</p>
        </div>
        <EmptyState className="local-note-state" title="Base local" description="Conexión protegida" />
      </section>
    </div>
  );
}
