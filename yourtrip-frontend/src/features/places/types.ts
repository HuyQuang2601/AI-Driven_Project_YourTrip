export type CostKind = 'ADMISSION' | 'DISH' | 'ROOM' | 'CINEMA' | 'GENERAL'

export type Ticket = {
  costKind?: CostKind
  basis?: 'UNIT' | 'AVERAGE' | 'RANGE'
  maxAmount?: number | null
  menuScope?: string | null
  conditions?: string | null
  priceType: 'FREE' | 'FIXED' | 'FROM' | 'UNKNOWN' | 'VARIABLE'
  amount: number | null
  unit: 'PERSON' | 'VISIT' | 'UNSPECIFIED' | 'DISH' | 'ROOM_NIGHT' | 'TICKET'
  currency: 'VND'
  perPerson: boolean
  ticketLabel: string
  sourceUrl: string
  checkedAt?: string | null
  effectiveFrom?: string | null
  effectiveTo?: string | null
  admissionGroup?: string
  tariffYear?: number
  fareCode?: string
  audience?: string
  validity?: 'CURRENT' | 'EXPIRED' | 'UPCOMING' | 'UNDATED'
}

export type Place = {
  groups?: string[]
  distanceMeters?: number | null
  rating?: {stars:number;reviews:number;score:number} | null
  destinationId?: number
  travelers?: number
  trips?: number
  selections?: number
  adminImage?: Media | null
  categories?: string[]
  costKind?: CostKind
  id?: string | null
  name: string
  address: string
  price: Ticket | null
  otherPrices?: Ticket[]
  fallback?: string
}

export type Media = {
  imageUrl?: string | null
  image?: string | null
  sourceUrl?: string | null
  credit?: string | null
  license?: string | null
  title?: string | null
  licenseUrl?: string | null
}
export interface Destination {
  id: number
  name: string
  city: string
  areaId: number
  interest: string
  area: string
  travelers:number
  trips:number
  selections:number
  adminImage?:Place['adminImage']
  rating?: Place['rating']
  address?: string
  distanceMeters?: number
  groups?: string
  category: string
  costKind: CostKind
  estimatedVnd: number | null
  costConfirmed: boolean
  geoapifyPlaceId: string | null
  price: Ticket | null
  otherPrices?: Ticket[]
  open: boolean
}
