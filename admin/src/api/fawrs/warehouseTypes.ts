import { PageQuery } from './types';

export interface WarehouseVO {
  id: number;
  code: string;
  name: string;
  contactName?: string;
  contactPhone?: string;
  province?: string;
  city?: string;
  district?: string;
  address?: string;
  status: string;
  createTime?: string;
}

export interface WarehouseForm {
  id?: number;
  code: string;
  name: string;
  contactName?: string;
  contactPhone?: string;
  province?: string;
  city?: string;
  district?: string;
  address?: string;
}

export interface WarehouseQuery extends PageQuery {
  keyword?: string;
  status?: string;
}
