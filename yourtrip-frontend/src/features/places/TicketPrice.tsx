import type { Ticket, CostKind } from './types'

const currency = new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND'})
const dateLabel=(date:string)=>date.split('-').reverse().join('/')
export function verification(price:Ticket) {
  return price.checkedAt ? 'Xác minh '+dateLabel(price.checkedAt) : 'Chưa có ngày xác minh'
}

const unavailable = {
  DISH:'Chưa có thông tin giá món',
  ROOM:'Chưa có thông tin giá phòng',
  CINEMA:'Chưa có thông tin giá vé xem phim',
  ADMISSION:'Chưa có thông tin giá vé tham quan',
  GENERAL:'Chưa có thông tin chi phí',
}
const units = {DISH:'/món', ROOM_NIGHT:'/phòng/đêm', TICKET:'/vé', VISIT:'/lượt', UNSPECIFIED:''}

export function ticketLabel(price:Ticket|null, fallback:CostKind='ADMISSION') {
  const kind=price?.costKind ?? fallback
  if (!price || price.priceType==='UNKNOWN') return unavailable[kind]
  if (price.priceType==='VARIABLE') return 'Chi phí tùy dịch vụ'
  if (price.amount==null) return unavailable[kind]
  const reference=!price.checkedAt || (price.validity && price.validity!=='CURRENT')
  const note=reference ? (price.validity==='UPCOMING'?'Giá chưa áp dụng · ':'Giá tham khảo gần nhất · ') : ''
  if (price.priceType==='FREE' && !reference && price.sourceUrl)
    return kind==='ADMISSION' ? 'Miễn phí vào cửa' : 'Miễn phí'
  const unit=price.perPerson || price.unit==='PERSON' ? '/'+(price.audience || 'người') : units[price.unit] ?? ''
  const value=price.basis==='RANGE' && price.maxAmount!=null
    ? price.amount.toLocaleString('vi-VN')+'–'+currency.format(price.maxAmount) : currency.format(price.amount)
  const prefix=price.basis==='AVERAGE'?'Trung bình ':price.priceType==='FROM'?'Từ ':''
  const type=kind==='CINEMA'?'Vé xem phim ':kind==='ADMISSION'?'Vé tham quan · ':''
  return note+type+(kind==='CINEMA'?prefix.toLowerCase():prefix)+value+unit
}

export function priceContext(price:Ticket) {
  return [price.ticketLabel,price.menuScope && 'Phạm vi tính trung bình: '+price.menuScope,price.conditions].filter(Boolean).join(' · ')
}

export function TicketPrice({price, costKind, detail = false}: {price: Ticket | null; costKind?:CostKind; detail?: boolean}) {
  const amount=ticketLabel(price,costKind)
  if (!price) return <span className="ticket unknown">{amount}</span>
  return <div className="ticket">
    <strong>{amount}</strong>
    <span>{priceContext(price)}</span>
    <small>{verification(price)}</small>
    {detail && <>
      {price.tariffYear && <span>Bảng giá năm {price.tariffYear}</span>}
      {(price.effectiveFrom || price.effectiveTo) && <span>
        {price.effectiveFrom ? 'Áp dụng từ '+dateLabel(price.effectiveFrom) : 'Áp dụng'}
        {price.effectiveTo && ' đến hết '+dateLabel(price.effectiveTo)}
      </span>}
      <span><a href={price.sourceUrl} target="_blank" rel="noreferrer">Nguồn giá ↗</a></span>
    </>}
  </div>
}
