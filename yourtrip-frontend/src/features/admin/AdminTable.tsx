import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Icon } from '../../shared/ui/Icon'

type Value = string | number | null | undefined
type Sort<T> = [string, (row:T)=>Value, 'desc'?]
type Filter<T> = [string, (row:T)=>string, string[]?]
type Props<T> = {
  rows:T[]
  label:string
  placeholder:string
  search:(row:T)=>Value[]
  filters:Filter<T>[]
  sorts:Sort<T>[]
  children:(page:T[])=>ReactNode
  busy?:boolean
}

const vi=new Intl.Collator('vi',{numeric:true,sensitivity:'base'})
const normalize=(text:string)=>text.toLowerCase().normalize('NFD').replace(/\p{M}/gu,'').replaceAll('đ','d')

function compare(a:Value,b:Value,descending:boolean) {
  // Missing prices and verification dates always follow known values.
  if(a==null || b==null)return Number(a==null)-Number(b==null)
  const result=typeof a==='number' && typeof b==='number'?a-b:vi.compare(String(a),String(b))
  return descending?-result:result
}

export function AdminTable<T>({rows,label,placeholder,search,filters,sorts,children,busy}:Props<T>){
  const [query,setQuery]=useState('')
  const [selected,select]=useState<Record<string,string>>({})
  const [sort,setSort]=useState(0)
  const [size,setSize]=useState(10)
  const [page,setPage]=useState(1)
  const top=useRef<HTMLDivElement>(null)
  const words=normalize(query.trim()).split(/\s+/).filter(Boolean)
  const [,value,direction]=sorts[sort]
  const matches=rows.filter(row=>{
    if(!filters.every(([key,get])=>!selected[key]||get(row)===selected[key]))return false
    if(!words.length)return true
    const text=normalize(search(row).join(' '))
    return words.every(word=>text.includes(word))
  }).sort((a,b)=>compare(value(a),value(b),direction==='desc'))
  const total=matches.length
  const last=Math.max(1,Math.ceil(total/size))
  const current=Math.min(page,last)
  const start=(current-1)*size
  useEffect(()=>{if(page>last)setPage(last)},[page,last])

  function go(next:number){
    setPage(next)
    top.current?.focus({preventScroll:true})
    top.current?.scrollIntoView({block:'start'})
  }
  const active=query!==''||Object.values(selected).some(Boolean)||sort!==0
  return <>
    <div className="table-tools">
      <label>{label}<input type="search" value={query} placeholder={placeholder}
        onChange={e=>{setQuery(e.target.value);setPage(1)}}/></label>
      {filters.map(([key,get,options])=>{
        const choices=options??[...new Set([...rows.map(get),selected[key]].filter(Boolean))].sort(vi.compare)
        return <label key={key}>{key}<select value={selected[key]??''}
          onChange={e=>{select({...selected,[key]:e.target.value});setPage(1)}}>
          <option value="">Tất cả</option>
          {choices.map(option=><option key={option}>{option}</option>)}
        </select></label>
      })}
      <label>Sắp xếp<select value={sort} onChange={e=>{setSort(Number(e.target.value));setPage(1)}}>
        {sorts.map(([name],i)=><option key={name} value={i}>{name}</option>)}
      </select></label>
    </div>
    <div className="result-line" ref={top} tabIndex={-1}>
      <small aria-live="polite">{total?('Hiển thị '+(start+1)+'–'+Math.min(start+size,total)+' trong '+total+' kết quả'):'0 kết quả'}</small>
      {active&&<button onClick={()=>{setQuery('');select({});setSort(0);setPage(1)}}>Đặt lại</button>}
    </div>
    {total?children(matches.slice(start,start+size)):!busy&&
      <p className="panel">{rows.length?'Không có kết quả phù hợp. Hãy thử đổi từ khóa hoặc bộ lọc.':'Chưa có dữ liệu.'}</p>}
    {total>0&&<nav aria-label="Phân trang" className="pager">
      <label>Số dòng<select value={size} onChange={e=>{setSize(Number(e.target.value));go(1)}}>
        {[5,10,20,50].map(n=><option key={n}>{n}</option>)}
      </select></label>
      <div>
        <button aria-label="Trang trước" disabled={current===1} onClick={()=>go(current-1)}><Icon name="back"/></button>
        <label>Trang<select value={current} onChange={e=>go(Number(e.target.value))}>
          {Array.from({length:last},(_,i)=><option key={i}>{i+1}</option>)}
        </select></label>
        <span>/ {last}</span>
        <button aria-label="Trang sau" disabled={current===last} onClick={()=>go(current+1)}><Icon name="next"/></button>
      </div>
    </nav>}
  </>
}
