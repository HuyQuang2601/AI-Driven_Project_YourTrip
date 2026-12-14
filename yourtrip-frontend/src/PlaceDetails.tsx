import { slides, Credit } from './Region'
import { useEffect, useRef, useState } from 'react'
import './place-details.css'

export type Ticket = {
  priceType: 'FREE' | 'FIXED' | 'FROM' | 'UNKNOWN' | 'VARIABLE'
  amount: number | null
  unit: 'PERSON' | 'VISIT' | 'UNSPECIFIED'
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
  id?: string | null
  name: string
  address: string
  price: Ticket | null
  otherPrices?: Ticket[]
  fallback?: string
}

type Media = {image: string | null; sourceUrl: string; credit: string; license: string; title?: string; licenseUrl?: string}
const requests = new Map<string, Promise<Media | null>>()

function getMedia(id: string) {
  const pending = requests.get(id)
  if (pending) return pending
  const request = fetch('/api/places/details?id=' + encodeURIComponent(id))
    .then(async response => response.ok ? await response.json() as Media : null)
    .catch(() => null)
    .finally(() => requests.delete(id))
  requests.set(id, request)
  return request
}

const currency = new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND'})
const dateLabel=(date:string)=>date.split('-').reverse().join('/')
export function verification(price:Ticket) {
  return price.checkedAt ? 'Xác minh '+dateLabel(price.checkedAt) : 'Chưa có ngày xác minh'
}

export function ticketLabel(price:Ticket|null) {
  if (price && (!price.checkedAt || (price.validity && price.validity!=='CURRENT'))) {
    const note=price.validity==='UPCOMING'?'Giá chưa áp dụng':'Giá tham khảo gần nhất'
    return note+' · '+amountLabel(price)
  }
  return amountLabel(price)
}

function amountLabel(price:Ticket|null) {
  if (price?.priceType==='FREE') return price.checkedAt && (!price.validity || price.validity==='CURRENT') ? 'Miễn phí vào cửa' : '0 ₫'
  if (price?.priceType==='VARIABLE') return 'Chi phí tùy dịch vụ'
  if (!price || price.priceType==='UNKNOWN' || price.amount==null) return 'Chưa có thông tin giá vé'
  const unit=price.perPerson?'/'+(price.audience || 'người'):price.unit==='VISIT'?'/lượt':''
  return (price.priceType==='FROM'?'Từ ':'')+currency.format(price.amount)+unit
}

export function TicketPrice({price, detail = false}: {price: Ticket | null; detail?: boolean}) {
  const amount=ticketLabel(price)
  if (!price) return <span className="ticket unknown">{amount}</span>
  return <div className="ticket">
    <strong>{amount}</strong>
    <span>{price.ticketLabel}</span>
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

function Picture({media, place, detail = false}: {media: Media | null; place: Place; detail?: boolean}) {
  const [broken,setBroken] = useState(false)
  const [loaded,setLoaded] = useState<string>()
  const image = !broken && media?.image && /^(https?:\/\/|\/images\/)/i.test(media.image) ? media.image : null
  return <>
    <div className="place-picture" style={image && loaded!==image
      ? {backgroundImage:'url('+slides[0].image+')',backgroundSize:'cover',backgroundPosition:'center'}
      : undefined}>
      <img style={image && loaded!==image ? {opacity:0}:undefined} key={image || "fallback"} onLoad={()=>setLoaded(image ?? undefined)} alt={image ? place.name : ''} loading="lazy" referrerPolicy="no-referrer"
        src={image || place.fallback || slides[0].image} onError={()=>setBroken(true)}/>
      {(!image || loaded!==image) && !place.fallback && <span>Ảnh minh họa</span>}
    </div>
    <div className="image-credit">
      {(!image || loaded!==image) && !place.fallback && <Credit/>}
      {image && loaded===image && media && <>
        <a href={media.sourceUrl || image} target="_blank" rel="noreferrer" title={media.title || undefined}>
          {media.title ? (detail ? media.title : 'Wikimedia Commons') : 'Nguồn ảnh'}</a>
        {media.credit && <> · {media.credit}</>}
        {media.license && <> · {media.licenseUrl
          ? <a href={media.licenseUrl} target="_blank" rel="noreferrer">{media.license}</a>
          : media.license}</>}
        {detail && media.title && <div>Wikimedia Commons · Ảnh thu nhỏ, cắt theo khung trên thẻ.</div>}
      </>}
    </div>
  </>
}

export function PlaceCard({place, featured = false, status}: {place: Place; featured?: boolean; status?: string}) {
  // A restricted fare is informative only. Never imply it applies to every visitor.
  const restricted = !place.price && place.otherPrices?.find(item=>
    item.fareCode==='INTERNATIONAL' || item.fareCode==='CHILD')
  const dialog = useRef<HTMLDialogElement>(null)
  const [opened,setOpened] = useState(false)
  const [media,setMedia] = useState<Media | null>(null)
  const card = useRef<HTMLElement>(null)
  const [visible,setVisible] = useState(featured)
  useEffect(()=>{
    if (featured || !card.current || !place.id) return
    const observer = new IntersectionObserver(entries=>{
      if(entries.some(entry=>entry.isIntersecting)){
        setVisible(true)
        observer.disconnect()
      }
    })
    observer.observe(card.current)
    return ()=>observer.disconnect()
  },[featured,place.id])
  const reviewed = slides.find(slide=>slide.id===place.id)
  const load = (visible || opened) && !reviewed
  useEffect(()=>{
    if (!load || !place.id) return
    let active = true
    getMedia(place.id).then(result => { if (active) setMedia(result) })
    return ()=>{ active = false }
  },[load,place.id])
  return <article ref={card} className="place-card">
    <Picture media={reviewed ?? media} place={place}/>
    <h3><button aria-haspopup="dialog" onClick={()=>{
      setOpened(true)
      dialog.current?.showModal()
    }}>{place.name}<span aria-hidden="true">↗</span></button></h3>
    <p>{place.address}{status && ' · ' + status}</p>
    {restricted ? <div className="ticket">
      <strong>{ticketLabel(restricted)}</strong>
      <span>{restricted.ticketLabel}</span>
      <small>{verification(restricted)} · Chưa có giá vé tiêu chuẩn</small>
    </div> : <TicketPrice price={place.price}/>}
    <dialog className="place-dialog" ref={dialog} aria-label={place.name}>
      <button className="close-place" aria-label="Đóng" onClick={()=>dialog.current?.close()}>×</button>
      {opened && <>
        <Picture media={reviewed ?? media} place={place} detail/>
        <section>
          <h3>{place.name}</h3><p>{place.address}{status && ' · ' + status}</p>
          {restricted ? <p>Chưa có giá vé tiêu chuẩn. Các vé dưới đây chỉ áp dụng cho từng đối tượng.</p>
            : <TicketPrice price={place.price} detail/>}
          {!!place.otherPrices?.length && <details className="other-prices" open={!!restricted}>
            <summary>Loại vé và dịch vụ khác ({place.otherPrices.length})</summary>
            <p>Không cộng các mức giá này vào dự toán vé tiêu chuẩn.</p>
            {place.otherPrices.map(item=><TicketPrice key={item.fareCode} price={item} detail/>)}
          </details>}
          <a className="plan-link" href="/trips#ai">Lên lịch chuyến đi</a>
        </section>
      </>}
    </dialog>
  </article>
}
