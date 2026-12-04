import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { OrderForm } from './OrderForm';
import { orderService } from './orderService';
import type { OrderInput } from './orderTypes';

export function NewOrderPage() {
  const navigate = useNavigate();
  const [saving, setSaving] = useState(false);

  async function save(input: OrderInput) {
    setSaving(true);
    try {
      const created = await orderService.create(input);
      navigate(`/orders/${encodeURIComponent(created.id)}`, { replace: true });
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="new-order-page">
      <OrderForm
        saving={saving}
        onClose={() => navigate('/orders')}
        onSave={save}
      />
    </div>
  );
}
