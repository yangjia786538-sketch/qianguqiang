// Format validation only: identity ownership is verified by on-site staff, not by this form.
export function guestErrors(guest) {
  const name=String(guest.name||'').trim(),mobile=String(guest.mobile||'').trim(),id=String(guest.idCard||'').trim().toUpperCase();
  const errors={};
  if(!/^[\p{L}·• .'-]{2,50}$/u.test(name))errors.name='请填写游客真实姓名';
  if(!/^1[3-9]\d{9}$/.test(mobile))errors.mobile='请填写正确的11位手机号';
  let valid=/^\d{17}[\dX]$/.test(id);
  if(valid){const year=Number(id.slice(6,10)),month=Number(id.slice(10,12)),day=Number(id.slice(12,14));const date=new Date(year,month-1,day);const today=new Date();valid=year>=1800&&date.getFullYear()===year&&date.getMonth()===month-1&&date.getDate()===day&&date<=today;
    const weights=[7,9,10,5,8,4,2,1,6,3,7,9,10,5,8,4,2];const sum=weights.reduce((n,w,i)=>n+Number(id[i])*w,0);valid=valid&&'10X98765432'[sum%11]===id[17];}
  if(!valid)errors.idCard='请核对18位身份证号（末位支持X）';
  return errors;
}
export function normalizedGuest(guest){return {name:String(guest.name||'').trim(),mobile:String(guest.mobile||'').trim(),idCard:String(guest.idCard||'').trim().toUpperCase()};}
