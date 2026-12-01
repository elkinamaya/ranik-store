export interface ApiValidationDetails {
  [field: string]: string;
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly details: ApiValidationDetails = {},
  ) {
    super(message);
    this.name = 'ApiError';
  }
}
