"use client";
import ActionButton from '@/components/form/ActionButton';
import {confirmTrusteeKeyAction} from '@/app/actions/elections';
import {useRouter} from 'next/navigation';
export default function TrusteeKeyForm({id}:{id:number}){
    const router=useRouter();
    return <ActionButton label="Potwierdzam posiadanie klucza powierniczego" confirmMessage="Czy ukończyłeś konfigurację w Beleniosie i zachowałeś własny klucz prywatny w bezpiecznym miejscu? Nie przesyłaj klucza do MR Panelu." action={()=>confirmTrusteeKeyAction(id)} onSuccess={()=>router.refresh()}/>;
}
