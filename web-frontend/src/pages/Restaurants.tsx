import { useCallback, useEffect, useMemo, useState } from 'react';
import { MapPin, Pencil, Phone, Plus, RefreshCw, Store, Trash2, UtensilsCrossed } from 'lucide-react';
import { CATEGORIES, CATEGORY_LABEL, restApi, type Category, type Dish, type Restaurant, type RestError } from '../api/rest';
import type { ApiResult } from '../api/http';
import { Card, Empty, Field, ProtocolTag, Segmented, Sheet, Spinner, Switch } from '../components/ui';
import { money } from '../lib/format';
import { toast } from '../lib/store';

const GRADIENTS = [
  'linear-gradient(135deg, #ff9f0a, #ff375f)',
  'linear-gradient(135deg, #5e5ce6, #bf5af2)',
  'linear-gradient(135deg, #30d158, #40c8e0)',
  'linear-gradient(135deg, #0a84ff, #64d2ff)',
];

/** Shows the HTTP answer as a toast: "201 Created · 34 ms" or the error message of the service. */
function report(r: ApiResult, success: string) {
  if (r.ok) {
    toast('success', `${success} · HTTP ${r.status} · ${r.ms} ms`);
    return true;
  }
  const err = r.data as RestError | null;
  toast('error', `HTTP ${r.status || '—'} · ${err?.message ?? r.networkError ?? 'erreur'}`);
  return false;
}

const fieldErrors = (r: ApiResult | null) =>
  Object.fromEntries(((r?.data as RestError | null)?.fieldErrors ?? []).map((f) => [f.field, f.message]));

type RestaurantForm = { name: string; address: string; cuisineType: string; phone: string; active: boolean };
type DishForm = { name: string; description: string; price: string; category: Category; available: boolean };

export function Restaurants() {
  const [cuisine, setCuisine] = useState('ALL');
  const [all, setAll] = useState<Restaurant[]>([]);
  const [restaurants, setRestaurants] = useState<Restaurant[] | null>(null);
  const [selected, setSelected] = useState<number | null>(null);
  const [dishes, setDishes] = useState<Dish[] | null>(null);
  const [onlyAvailable, setOnlyAvailable] = useState<'ALL' | 'AVAILABLE'>('ALL');
  const [busyDish, setBusyDish] = useState<number | null>(null);

  const [restaurantSheet, setRestaurantSheet] = useState<{ edit: Restaurant | null; form: RestaurantForm; errors: Record<string, string> } | null>(null);
  const [dishSheet, setDishSheet] = useState<{ edit: Dish | null; form: DishForm; errors: Record<string, string> } | null>(null);
  const [saving, setSaving] = useState(false);

  const cuisines = useMemo(() => Array.from(new Set(all.map((r) => r.cuisineType).filter(Boolean))) as string[], [all]);
  const current = restaurants?.find((r) => r.id === selected) ?? all.find((r) => r.id === selected) ?? null;

  const loadRestaurants = useCallback(async () => {
    const everything = await restApi.listRestaurants(undefined, true);
    if (everything.ok && everything.data) setAll(everything.data);
    const r = await restApi.listRestaurants(cuisine === 'ALL' ? undefined : cuisine);
    if (r.ok && r.data) {
      setRestaurants(r.data);
      setSelected((s) => (s && r.data!.some((x) => x.id === s) ? s : r.data![0]?.id ?? null));
    } else {
      setRestaurants([]);
      report(r, '');
    }
  }, [cuisine]);

  const loadDishes = useCallback(async () => {
    if (selected == null) {
      setDishes(null);
      return;
    }
    const r = await restApi.listDishes(selected, onlyAvailable === 'AVAILABLE');
    setDishes(r.ok && r.data ? r.data : []);
  }, [selected, onlyAvailable]);

  useEffect(() => {
    loadRestaurants();
  }, [loadRestaurants]);

  useEffect(() => {
    loadDishes();
  }, [loadDishes]);

  // ---- restaurant CRUD ----
  const openRestaurant = (edit: Restaurant | null) =>
    setRestaurantSheet({
      edit,
      errors: {},
      form: edit
        ? { name: edit.name, address: edit.address, cuisineType: edit.cuisineType ?? '', phone: edit.phone ?? '', active: edit.active }
        : { name: '', address: '', cuisineType: '', phone: '', active: true },
    });

  const saveRestaurant = async () => {
    if (!restaurantSheet) return;
    setSaving(true);
    const { edit, form } = restaurantSheet;
    const r = edit ? await restApi.updateRestaurant(edit.id, form) : await restApi.createRestaurant(form);
    setSaving(false);
    if (report(r, edit ? 'Restaurant modifié (PUT)' : 'Restaurant créé (POST)')) {
      setRestaurantSheet(null);
      if (!edit && r.data) setSelected((r.data as Restaurant).id);
      loadRestaurants();
    } else {
      setRestaurantSheet({ ...restaurantSheet, errors: fieldErrors(r) });
    }
  };

  const deleteRestaurant = async () => {
    if (!current || !window.confirm(`Supprimer « ${current.name} » et tous ses plats ?`)) return;
    const r = await restApi.deleteRestaurant(current.id);
    if (report(r, 'Restaurant supprimé (DELETE)')) {
      setSelected(null);
      loadRestaurants();
    }
  };

  // ---- dish CRUD ----
  const openDish = (edit: Dish | null) =>
    setDishSheet({
      edit,
      errors: {},
      form: edit
        ? { name: edit.name, description: edit.description ?? '', price: String(edit.price), category: edit.category, available: edit.available }
        : { name: '', description: '', price: '', category: 'MAIN', available: true },
    });

  const saveDish = async () => {
    if (!dishSheet || selected == null) return;
    setSaving(true);
    const { edit, form } = dishSheet;
    const body = { ...form, price: form.price === '' ? null : Number(form.price) } as unknown as Dish;
    const r = edit ? await restApi.updateDish(edit.id, body) : await restApi.createDish(selected, body);
    setSaving(false);
    if (report(r, edit ? 'Plat modifié (PUT)' : 'Plat ajouté (POST)')) {
      setDishSheet(null);
      loadDishes();
    } else {
      setDishSheet({ ...dishSheet, errors: fieldErrors(r) });
    }
  };

  const toggle = async (dish: Dish) => {
    setBusyDish(dish.id);
    const r = await restApi.setAvailability(dish.id, !dish.available);
    setBusyDish(null);
    if (report(r, dish.available ? 'Plat indisponible (PATCH)' : 'Plat disponible (PATCH)')) loadDishes();
  };

  const removeDish = async (dish: Dish) => {
    if (!window.confirm(`Supprimer « ${dish.name} » ?`)) return;
    if (report(await restApi.deleteDish(dish.id), 'Plat supprimé (DELETE)')) loadDishes();
  };

  return (
    <div className="grid grid-5-7">
      <Card
        title="Restaurants"
        subtitle={<>GET /api/v1/restaurants{cuisine !== 'ALL' ? `?cuisineType=${cuisine}` : ''}</>}
        icon={<Store size={18} />}
        actions={
          <>
            <button className="btn btn-ghost btn-icon btn-sm" onClick={loadRestaurants} aria-label="Rafraîchir">
              <RefreshCw size={15} />
            </button>
            <button className="btn btn-primary btn-sm" onClick={() => openRestaurant(null)}>
              <Plus size={15} /> Restaurant
            </button>
          </>
        }
      >
        <Segmented
          value={cuisine}
          onChange={setCuisine}
          options={[{ value: 'ALL', label: 'Toutes cuisines' }, ...cuisines.map((c) => ({ value: c, label: c }))]}
        />
        <div className="list" style={{ marginTop: 14 }}>
          {restaurants === null && <Empty icon={<Spinner size={22} />}>Chargement…</Empty>}
          {restaurants?.length === 0 && <Empty icon={<Store size={26} />}>Aucun restaurant.</Empty>}
          {restaurants?.map((r, i) => (
            <div key={r.id} className={`list-item clickable ${r.id === selected ? 'selected' : ''}`} onClick={() => setSelected(r.id)}>
              <div className="avatar" style={{ background: GRADIENTS[i % GRADIENTS.length] }}>
                {r.name.slice(0, 1).toUpperCase()}
              </div>
              <div className="grow">
                <div className="row-between">
                  <span className="title">{r.name}</span>
                  <span className="faint small">#{r.id}</span>
                </div>
                <div className="sub">
                  {r.cuisineType ?? '—'} · {r.address}
                </div>
              </div>
            </div>
          ))}
        </div>
      </Card>

      <Card
        title={current ? current.name : 'Plats'}
        subtitle={current ? `GET /api/v1/restaurants/${current.id}/dishes${onlyAvailable === 'AVAILABLE' ? '?available=true' : ''}` : 'Choisissez un restaurant'}
        icon={<UtensilsCrossed size={18} />}
        actions={
          current && (
            <>
              <button className="btn btn-ghost btn-icon btn-sm" onClick={() => openRestaurant(current)} aria-label="Modifier le restaurant">
                <Pencil size={15} />
              </button>
              <button className="btn btn-danger btn-icon btn-sm" onClick={deleteRestaurant} aria-label="Supprimer le restaurant">
                <Trash2 size={15} />
              </button>
              <button className="btn btn-primary btn-sm" onClick={() => openDish(null)}>
                <Plus size={15} /> Plat
              </button>
            </>
          )
        }
      >
        {current && (
          <div className="row small muted" style={{ marginBottom: 14, gap: 16 }}>
            <span className="row" style={{ gap: 6 }}><MapPin size={14} /> {current.address}</span>
            {current.phone && <span className="row" style={{ gap: 6 }}><Phone size={14} /> {current.phone}</span>}
            <ProtocolTag protocol="REST" />
          </div>
        )}
        {current && (
          <Segmented
            value={onlyAvailable}
            onChange={setOnlyAvailable}
            options={[{ value: 'ALL', label: 'Tous les plats' }, { value: 'AVAILABLE', label: 'Disponibles' }]}
          />
        )}
        <div className="list" style={{ marginTop: 12 }}>
          {current && dishes === null && <Empty icon={<Spinner size={22} />}>Chargement…</Empty>}
          {dishes?.length === 0 && <Empty icon={<UtensilsCrossed size={26} />}>Aucun plat.</Empty>}
          {dishes?.map((d) => (
            <div key={d.id} className={`dish-row ${d.available ? '' : 'off'}`}>
              <div style={{ minWidth: 0 }}>
                <div className="row" style={{ gap: 8 }}>
                  <span className="title" style={{ fontWeight: 600 }}>{d.name}</span>
                  <span className="tag">{CATEGORY_LABEL[d.category]}</span>
                  <span className="faint small">#{d.id}</span>
                </div>
                <div className="sub muted small">{d.description}</div>
              </div>
              <span className="price">{money(d.price)}</span>
              <div className="row" style={{ gap: 6, flexWrap: 'nowrap' }}>
                <Switch on={d.available} disabled={busyDish === d.id} onChange={() => toggle(d)} label="Disponible" />
                <button className="btn btn-ghost btn-icon btn-sm" onClick={() => openDish(d)} aria-label="Modifier">
                  <Pencil size={14} />
                </button>
                <button className="btn btn-ghost btn-icon btn-sm" onClick={() => removeDish(d)} aria-label="Supprimer">
                  <Trash2 size={14} color="var(--red)" />
                </button>
              </div>
            </div>
          ))}
        </div>
      </Card>

      {restaurantSheet && (
        <Sheet
          title={restaurantSheet.edit ? 'Modifier le restaurant' : 'Nouveau restaurant'}
          subtitle={restaurantSheet.edit ? `PUT /api/v1/restaurants/${restaurantSheet.edit.id}` : 'POST /api/v1/restaurants · validé par @Valid côté serveur'}
          onClose={() => setRestaurantSheet(null)}
          actions={
            <>
              <button className="btn" onClick={() => setRestaurantSheet(null)}>Annuler</button>
              <button className="btn btn-primary" onClick={saveRestaurant} disabled={saving}>
                {saving && <Spinner />} Enregistrer
              </button>
            </>
          }
        >
          <div className="form-grid">
            {(['name', 'address', 'cuisineType', 'phone'] as const).map((key) => (
              <Field
                key={key}
                className={key === 'address' ? 'full' : ''}
                label={{ name: 'Nom *', address: 'Adresse *', cuisineType: 'Cuisine', phone: 'Téléphone' }[key]}
                error={restaurantSheet.errors[key]}
              >
                <input
                  className={`input ${restaurantSheet.errors[key] ? 'invalid' : ''}`}
                  value={restaurantSheet.form[key]}
                  onChange={(e) => setRestaurantSheet({ ...restaurantSheet, form: { ...restaurantSheet.form, [key]: e.target.value } })}
                />
              </Field>
            ))}
            <div className="row full">
              <Switch
                on={restaurantSheet.form.active}
                onChange={(v) => setRestaurantSheet({ ...restaurantSheet, form: { ...restaurantSheet.form, active: v } })}
                label="Actif"
              />
              <span>Restaurant actif</span>
            </div>
          </div>
          <p className="faint small" style={{ marginTop: 14 }}>
            Astuce démo : laissez le nom vide pour voir la réponse 400 avec les erreurs par champ.
          </p>
        </Sheet>
      )}

      {dishSheet && (
        <Sheet
          title={dishSheet.edit ? 'Modifier le plat' : 'Nouveau plat'}
          subtitle={dishSheet.edit ? `PUT /api/v1/dishes/${dishSheet.edit.id}` : `POST /api/v1/restaurants/${selected}/dishes`}
          onClose={() => setDishSheet(null)}
          actions={
            <>
              <button className="btn" onClick={() => setDishSheet(null)}>Annuler</button>
              <button className="btn btn-primary" onClick={saveDish} disabled={saving}>
                {saving && <Spinner />} Enregistrer
              </button>
            </>
          }
        >
          <div className="form-grid">
            <Field label="Nom *" error={dishSheet.errors.name}>
              <input className="input" value={dishSheet.form.name} onChange={(e) => setDishSheet({ ...dishSheet, form: { ...dishSheet.form, name: e.target.value } })} />
            </Field>
            <Field label="Prix (TND) *" error={dishSheet.errors.price} hint="minimum 0.01">
              <input
                className="input"
                inputMode="decimal"
                value={dishSheet.form.price}
                onChange={(e) => setDishSheet({ ...dishSheet, form: { ...dishSheet.form, price: e.target.value } })}
              />
            </Field>
            <Field label="Catégorie *" error={dishSheet.errors.category}>
              <select
                className="select"
                value={dishSheet.form.category}
                onChange={(e) => setDishSheet({ ...dishSheet, form: { ...dishSheet.form, category: e.target.value as Category } })}
              >
                {CATEGORIES.map((c) => (
                  <option key={c} value={c}>
                    {CATEGORY_LABEL[c]} ({c})
                  </option>
                ))}
              </select>
            </Field>
            <div className="row" style={{ alignSelf: 'end', height: 40 }}>
              <Switch
                on={dishSheet.form.available}
                onChange={(v) => setDishSheet({ ...dishSheet, form: { ...dishSheet.form, available: v } })}
                label="Disponible"
              />
              <span>Disponible</span>
            </div>
            <Field label="Description" className="full" error={dishSheet.errors.description}>
              <textarea
                className="input"
                value={dishSheet.form.description}
                onChange={(e) => setDishSheet({ ...dishSheet, form: { ...dishSheet.form, description: e.target.value } })}
              />
            </Field>
          </div>
        </Sheet>
      )}
    </div>
  );
}
