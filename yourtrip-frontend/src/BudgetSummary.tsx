import { ticketLabel, verification, type Ticket } from './PlaceDetails'

export type Quote = {
  priceType: Ticket['priceType']
  price: Ticket | null
  cost: number | null
  minimumCost: number | null
}

const reasons = {
  REFERENCE:'Chưa có giá xác minh áp dụng',
  UNKNOWN:'Chưa có thông tin giá vé',
  VARIABLE:'Chi phí tùy dịch vụ',
  GUESTS:'Chưa biết số khách áp dụng',
  UNIT:'Chưa đủ thông tin về đơn vị tính',
  FROM:'Mới tính mức khởi điểm',
}
const statusText = {
  OVER:'Chi phí tối thiểu đã vượt ngân sách',
  INCOMPLETE:'Chưa thể xác nhận lịch trình nằm trong ngân sách',
  WITHIN:'Trong ngân sách',
}

export type Estimate = {
  confirmed: string
  minimum: string
  missing: {day:number;name:string;reason:keyof typeof reasons}[]
  status: keyof typeof statusText
}
const vnd=new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND'})
const money=(value:string|number|bigint)=>vnd.format(BigInt(value))

export function ActivityPrice({quote}:{quote:Quote}) {
  const {price,cost,minimumCost}=quote
  return <div className="activity-price">
    {price && <small>{ticketLabel(price)} · {price.ticketLabel} · {verification(price)}</small>}
    {price?.admissionGroup && <small>Ngũ Hành Sơn và Thủy Sơn dùng chung một vé nếu cùng ngày.</small>}
    {cost!=null ? <b>{price?.priceType==='FREE' && cost===0 ? null : money(cost)}</b>
      : minimumCost!=null ? <b>Tối thiểu {money(minimumCost)}</b>
      : <small>{price && quote.priceType==='UNKNOWN' ? 'Chưa tính vào dự toán' : !price ? ticketLabel(null) : price.priceType==='VARIABLE' || price.priceType==='UNKNOWN'
        ? 'Chưa tính vào dự toán' : price.perPerson?'Chưa biết số khách áp dụng':'Chưa đủ đơn vị tính'}</small>}
  </div>
}

export function BudgetSummary({estimate,budget,guests}:{estimate:Estimate;budget:number;guests:number|null}) {
  const {confirmed,minimum,missing,status}=estimate
  const unpriced=missing.filter(item=>item.reason!=='FROM')
  const hasFrom=missing.some(item=>item.reason==='FROM')
  return <>
    <div className="cost-row">Ngân sách đặt<b>{money(budget)}</b></div>
    {guests!=null && <div className="cost-row">Khách áp dụng giá chuẩn<b>{guests}</b></div>}
    <div className="cost-row">Chi phí đã xác nhận<b>{money(confirmed)}</b></div>
    {(hasFrom || status==='OVER') && <div className="cost-row">Chi phí tối thiểu<b>{money(minimum)}</b></div>}
    {status==='WITHIN' && <div className="cost-row">Còn lại<b>{money(BigInt(budget)-BigInt(confirmed))}</b></div>}
    <p className={'budget-note '+status}>{statusText[status]}</p>
    {hasFrom && unpriced.length>0 && <p>Chi phí tối thiểu chưa bao gồm các khoản chưa có giá hoặc chưa đủ thông tin.</p>}
    {missing.length>0 && <details className="missing-costs">
      <summary>{unpriced.length ? 'Chưa tính vé cho '+unpriced.length+' lượt tham quan' : 'Chưa xác nhận giá cuối cùng'}{hasFrom && unpriced.length>0?' · Có vé giá khởi điểm':''}</summary>
      <ul>{missing.map((item,i)=><li key={i}>Ngày {item.day} · {item.name}<small>{reasons[item.reason]}</small></li>)}</ul>
    </details>}
  </>
}
