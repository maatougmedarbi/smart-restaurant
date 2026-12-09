import { call } from './http';

/** REST API of the Restaurant Service (contracts/openapi/restaurant-v1.yaml), called through the gateway. */

export interface Restaurant {
  id: number;
  name: string;
  address: string;
  cuisineType: string | null;
  phone: string | null;
  active: boolean;
}

export type RestaurantInput = Omit<Restaurant, 'id'>;

export type Category = 'STARTER' | 'MAIN' | 'DESSERT' | 'DRINK';
export const CATEGORIES: Category[] = ['STARTER', 'MAIN', 'DESSERT', 'DRINK'];
export const CATEGORY_LABEL: Record<Category, string> = { STARTER: 'Entrée', MAIN: 'Plat', DESSERT: 'Dessert', DRINK: 'Boisson' };

export interface Dish {
  id: number;
  restaurantId: number;
  name: string;
  description: string | null;
  price: number;
  available: boolean;
  category: Category;
}

export type DishInput = Omit<Dish, 'id' | 'restaurantId'>;

/** Error JSON of the Restaurant Service (@RestControllerAdvice). */
export interface RestError {
  status: number;
  error: string;
  message: string;
  path: string;
  fieldErrors: { field: string; message: string }[];
}

const BASE = '/api/v1';

const rest = <T>(method: string, path: string, json?: unknown, silent = false) =>
  call<T>({ protocol: 'REST', label: `${method} ${BASE}${path}`, method, url: `${BASE}${path}`, json, silent });

export const restApi = {
  listRestaurants: (cuisineType?: string, silent = false) =>
    rest<Restaurant[]>('GET', `/restaurants${cuisineType ? `?cuisineType=${encodeURIComponent(cuisineType)}` : ''}`, undefined, silent),
  getRestaurant: (id: number | string) => rest<Restaurant>('GET', `/restaurants/${id}`),
  createRestaurant: (input: Partial<RestaurantInput>) => rest<Restaurant>('POST', '/restaurants', input),
  updateRestaurant: (id: number, input: Partial<RestaurantInput>) => rest<Restaurant>('PUT', `/restaurants/${id}`, input),
  deleteRestaurant: (id: number) => rest<void>('DELETE', `/restaurants/${id}`),

  listDishes: (restaurantId: number | string, onlyAvailable = false, silent = false) =>
    rest<Dish[]>('GET', `/restaurants/${restaurantId}/dishes${onlyAvailable ? '?available=true' : ''}`, undefined, silent),
  getDish: (id: number | string) => rest<Dish>('GET', `/dishes/${id}`),
  createDish: (restaurantId: number, input: Partial<DishInput> | Record<string, unknown>) =>
    rest<Dish>('POST', `/restaurants/${restaurantId}/dishes`, input),
  updateDish: (id: number, input: Partial<DishInput>) => rest<Dish>('PUT', `/dishes/${id}`, input),
  setAvailability: (id: number, available: boolean) => rest<Dish>('PATCH', `/dishes/${id}/availability`, { available }),
  deleteDish: (id: number) => rest<void>('DELETE', `/dishes/${id}`),
};
