import { apiRequest } from '../../api/client';
import type { StoreProfile, StoreProfileUpdate } from './storeProfileTypes';

export function getStoreProfile() {
  return apiRequest<StoreProfile>('/api/store-profile');
}

export function updateStoreProfile(profile: StoreProfileUpdate) {
  return apiRequest<StoreProfile>('/api/store-profile', 'PUT', profile);
}
