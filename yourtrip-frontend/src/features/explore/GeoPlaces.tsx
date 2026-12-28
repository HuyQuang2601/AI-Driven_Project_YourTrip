import { Skeleton } from '../../shared/ui/Motion'
import { matchesQuery } from './search'
import { useFavorites } from '../places/favorites'
import { region, scope } from '../../shared/config/Region'
import { useCallback, useEffect, useRef, useState } from 'react'
import type { Place } from '../places/types'
import { PlaceCard } from '../places/PlaceDetails'
import './explore.css'

type Group = keyof typeof region.groups
const groups = Object.keys(region.groups) as Group[]
type Page = {places: Place[];nextOffset:number|null}
type Feed = {next:number|null; loading:boolean; error?:string; rows:Map<string,Place>}
const initial = ():Feed => ({next:0,loading:false,rows:new Map()})

export function GeoPlaces({query,onlySaved}:{query:string;onlySaved:boolean}) {
  const favorites=useFavorites()
  useEffect(()=>setLimit(24),[query,onlySaved])
  const centerMap='https://www.openstreetmap.org/?mlat='+region.lat+'&mlon='+region.lon+'#map=10/'+region.lat+'/'+region.lon
  const [group,setGroup]=useState<Group|'all'>('all')
  const [updated,setUpdated]=useState(new Map<number,Place['rating']>())
  const [order,setOrder]=useState('distance')
  const [limit,setLimit]=useState(24)
  const [feeds,setFeeds]=useState(()=>Object.fromEntries(groups.map(key=>[key,initial()])) as Record<Group,Feed>)
  const pending=useRef(new Map<Group,AbortController>())

  const load=useCallback(async (key:Group,offset:number)=>{
    if(pending.current.has(key))return
    const controller=new AbortController()
    pending.current.set(key,controller)
    const update=(change:(feed:Feed)=>Feed)=>setFeeds(old=>({...old,[key]:change(old[key])}))
    update(feed=>({...feed,loading:true,error:undefined}))
    try{
      const res=await fetch('/api/places?group='+key+'&offset='+offset,{signal:controller.signal})
      if(!res.ok)throw new Error((await res.json().catch(()=>({}))).message || 'Không tải được nhóm này.')
      const page:Page=await res.json()
      if(controller.signal.aborted)return
      update(feed=>{
        const rows=new Map(feed.rows)
        page.places.forEach((p,i)=>{
          const id=p.id || key+'-'+offset+'-'+i
          rows.set(id,p)
        })
        const repeated=page.nextOffset!=null && (page.nextOffset<=offset ||
          (page.places.length>0 && rows.size===feed.rows.size))
        return {rows,loading:false,next:page.nextOffset,
          error:repeated?'Nguồn trả lại trang cũ. Chưa thể xác nhận đã tải đủ.':undefined}
      })
    }catch(e){
      if(!controller.signal.aborted)update(feed=>({...feed,loading:false,error:e instanceof Error?e.message:'Mất kết nối.'}))
    }finally{
      if(pending.current.get(key)===controller)pending.current.delete(key)
    }
  },[])
  useEffect(()=>{
    const requests=pending.current
    groups.forEach(key=>void load(key,0))
    return ()=>{requests.forEach(c=>c.abort()); requests.clear()}
  },[load])

  const active=group==='all'?groups:[group]
  const merged=new Map<string,Place>()
  for(const key of groups)for(const [id,p] of feeds[key].rows){
    const before=merged.get(id)
    const tags=[...new Set([...(before?.groups??[]),...(p.groups??[]),key])]
    const rating=p.destinationId && updated.has(p.destinationId)?updated.get(p.destinationId):p.rating
    merged.set(id,{...p,groups:tags,rating})
  }
  const places=Array.from(merged.entries()).filter(([,p])=>
    (group==='all'||p.groups?.includes(group)) && matchesQuery(query,p.name,p.address) &&
    (!onlySaved || favorites.has(p.id || 'local:'+p.destinationId)))
  const ranked=places.some(([,p])=>p.rating) || order==='score' || order==='reviews'
  places.sort(([,a],[,b])=>{
    if(order==='trips')return (b.trips??0)-(a.trips??0) || (b.selections??0)-(a.selections??0)
    if(order==='name')return a.name.localeCompare(b.name,'vi')
    if(order==='score' || order==='reviews'){
      const delta=(b.rating?.[order]??-1)-(a.rating?.[order]??-1)
      if(delta)return delta
    }
    return (a.distanceMeters??Infinity)-(b.distanceMeters??Infinity) || a.name.localeCompare(b.name,'vi')
  })
  const more=active.filter(key=>feeds[key].next!=null && !feeds[key].loading && !feeds[key].error)
  const loading=active.filter(key=>feeds[key].loading)
  const shown=places.slice(0,limit)
  return <section className="explore">
    <div className="section-title"><div><h2>{scope}</h2>
      <small>Khoảng cách đường thẳng · <a href={centerMap} target="_blank" rel="noreferrer">Xem tâm trên bản đồ ↗</a> · <a href="https://www.geoapify.com/">Geoapify</a> · <a href="https://www.openstreetmap.org/copyright">© OpenStreetMap contributors</a></small></div>
      <label className="category">Sắp xếp<select value={order} onChange={e=>{setOrder(e.target.value);setLimit(24)}}>
        <option value="distance">Gần hồ nhất</option><option value="name">Tên từ A đến Z</option>
        <option value="trips">Nhiều chuyến đã lưu</option>
        {ranked && <><option value="score">Được đánh giá cao</option><option value="reviews">Nhiều lượt đánh giá</option></>}
      </select></label>
    </div>
    <div className="explore-groups" role="group" aria-label="Loại địa điểm">
      {(['all',...groups] as const).map(key=><button key={key} aria-pressed={key===group}
        onClick={()=>{setGroup(key);setOrder('distance');setLimit(24)}}>
        {key==='all'?'Tất cả':region.groups[key].label}</button>)}
    </div>
    <p role="status">Hiển thị {shown.length} / {places.length} địa điểm đã tải
      {loading.length>0?' · Đang tải '+loading.map(key=>region.groups[key].label).join(', '):more.length?' · Còn trang tiếp theo':''}
    </p>
    {active.map(key=>feeds[key].error && <p key={key} role="alert">{region.groups[key].label} · {feeds[key].error}{' '}
      <button onClick={()=>void load(key,feeds[key].next??0)}>Thử lại</button></p>)}
    {!shown.length && (loading.length ? <Skeleton cards label="Đang tải địa điểm"/> :
      !active.some(k=>feeds[k].error) && <p className="empty">Không có địa điểm phù hợp trong dữ liệu đã tải. {more.length?'Hãy tải trang tiếp theo hoặc đổi bộ lọc.':'Hãy thử đổi bộ lọc.'}</p>)}
    <ul className="cards">{shown.map(([id,p])=><li className="geo-result" key={id}><PlaceCard place={p} onRatingChange={(key,rating)=>setUpdated(prev=>new Map(prev).set(key,rating))}/></li>)}</ul>
    <div className="explore-actions">
      {shown.length<places.length && <button className="primary" onClick={()=>setLimit(limit+24)}>Hiển thị thêm</button>}
      {more.length>0 && <button onClick={()=>{
        for(const key of more)void load(key,feeds[key].next!)
        if(limit>=places.length)setLimit(limit+24)
      }}>Tải trang tiếp theo</button>}
    </div>
  </section>
}
