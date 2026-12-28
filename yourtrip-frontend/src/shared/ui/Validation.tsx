import { createContext, useContext, useId, useState, type ComponentPropsWithoutRef, type ReactNode } from 'react'

type Control = HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement
type Errors = Record<string,string>
const FieldErrors = createContext<Errors>({})

const requiredMessages:Record<string,string>={
  email:'Vui lòng nhập email.',
  password:'Vui lòng nhập mật khẩu.',
  days:'Vui lòng nhập số ngày.',
  budget:'Vui lòng nhập ngân sách.',
  label:'Vui lòng nhập tên khoản chi.',
  amount:'Vui lòng nhập số tiền.',
  cost:'Vui lòng nhập chi phí dự kiến.',
  place:'Vui lòng chọn điểm đến.',
  startDate:'Vui lòng chọn ngày khởi hành.',
  area:'Vui lòng chọn khu vực.',
  category:'Vui lòng nhập nhóm hoạt động.',
  interest:'Vui lòng nhập sở thích.',
  source:'Vui lòng nhập nguồn thông tin.',
  ticketLabel:'Vui lòng nhập tên vé.',
  sourceUrl:'Vui lòng nhập đường dẫn nguồn giá.',
}

function issue(field:Control):string {
  const {value,validity,type}=field
  if(validity.badInput)return type==='date'?'Ngày chưa hợp lệ.':'Vui lòng nhập một số hợp lệ.'
  if(validity.valueMissing || (field.required && type!=='password' && !value.trim())){
    if(requiredMessages[field.name])return requiredMessages[field.name]
    if(field instanceof HTMLSelectElement)return 'Vui lòng chọn một mục.'
    if(type==='date')return 'Vui lòng chọn ngày.'
    return 'Vui lòng điền thông tin này.'
  }
  if(!value)return ''
  if(field instanceof HTMLInputElement){
    if(type==='email' && (validity.typeMismatch || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)))
      return 'Email không hợp lệ. Ví dụ: ten@example.com.'
    if(type==='url'){
      const error='Vui lòng nhập đường dẫn hợp lệ bắt đầu bằng http:// hoặc https://.'
      try{
        const url=new URL(value)
        if(!/^https?:\/\//i.test(value)||!url.hostname||url.username||url.password||/[\s\\]/.test(value))return error
      }catch{return error}
    }
    if(type==='number'){
      if(!Number.isInteger(field.valueAsNumber))return 'Vui lòng nhập số nguyên.'
      if(validity.rangeUnderflow)return 'Giá trị tối thiểu là '+Number(field.min).toLocaleString('vi-VN')+'.'
      if(validity.rangeOverflow)return 'Giá trị tối đa là '+Number(field.max).toLocaleString('vi-VN')+'.'
    }
    if(type==='date'){
      if(validity.rangeUnderflow)return 'Ngày xác minh không được trước '+field.min.split('-').reverse().join('/')+'.'
      if(validity.rangeOverflow)return 'Ngày xác minh không được ở tương lai.'
    }
    if(field.minLength>0 && value.length<field.minLength)return 'Vui lòng nhập ít nhất '+field.minLength+' ký tự.'
  }
  if(validity.tooLong)return 'Nội dung vượt quá độ dài cho phép.'
  return validity.valid?'':'Vui lòng kiểm tra lại thông tin này.'
}

type FormProps=ComponentPropsWithoutRef<'form'> & {
  validate?:(data:FormData)=>Errors
  serverErrors?:Errors
}

export function Form({onSubmit,onChange,validate,serverErrors,children,...props}:FormProps){
  const [errors,setErrors]=useState<Errors>({})
  function check(form:HTMLFormElement,submit:boolean){
    const fields=Array.from(form.elements).filter((el):el is Control=>
      (el instanceof HTMLInputElement||el instanceof HTMLSelectElement||el instanceof HTMLTextAreaElement)
      && !!el.name && el.willValidate && !el.closest('[hidden]'))
    const extra=validate?.(new FormData(form))
    const next:Errors={}
    for(const field of fields){
      if(!submit && !errors[field.name])continue
      const text=issue(field)||extra?.[field.name]
      if(text)next[field.name]=text
    }
    setErrors(next)
    const first=fields.find(field=>next[field.name])
    if(first && submit){
      first.focus({preventScroll:true})
      first.scrollIntoView({block:'center'})
    }
    return !first
  }
  return <form {...props} noValidate onReset={()=>setErrors({})}
    onSubmit={event=>{
      event.preventDefault()
      if(check(event.currentTarget,true))onSubmit?.(event)
    }}
    onChange={event=>{
      if(Object.keys(errors).length)check(event.currentTarget,false)
      onChange?.(event)
    }}>
    <FieldErrors.Provider value={{...serverErrors,...errors}}>{children}</FieldErrors.Provider>
  </form>
}

function Field({name,render}:{name:string;render:(aria:{'aria-invalid'?:boolean;'aria-describedby'?:string})=>ReactNode}){
  const id=useId()
  const error=useContext(FieldErrors)[name]
  return <>
    {render(error?{'aria-invalid':true,'aria-describedby':id}:{})}
    {error&&<span className="field-error" role="alert" id={id}>{error}</span>}
  </>
}

export function Input(props:ComponentPropsWithoutRef<'input'> & {name:string}){
  return <Field name={props.name} render={aria=><input {...props} {...aria}/>}/>
}
export function Select(props:ComponentPropsWithoutRef<'select'> & {name:string}){
  return <Field name={props.name} render={aria=><select {...props} {...aria}/>}/>
}
export function Textarea(props:ComponentPropsWithoutRef<'textarea'> & {name:string}){
  return <Field name={props.name} render={aria=><textarea {...props} {...aria}/>}/>
}
