/*
 * Copyright (C) 2026 Stowarzyszenie Młodzi Razem
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
"use client";
import {useId,useRef,useState} from 'react';
import {useFormState} from '@/components/form/ActionForm';
import formStyles from '@/components/form/Form.module.scss';
import styles from './Elections.module.scss';
import {graphicError,LANTERN_GRAPHIC_TYPES} from './graphicLimits';

export function GraphicField({label,allowRemove=false}:{label:string;allowRemove?:boolean}) {
    const id=useId();
    const inputRef=useRef<HTMLInputElement>(null);
    const [remove,setRemove]=useState(false);
    const {pending,invalidFields}=useFormState();
    const [error,setError]=useState<string|null>(null);
    return <div className={styles.graphicField}>
        <label className={formStyles.label} htmlFor={id}>{label}</label>
        <div className={styles.graphicPicker}>
            <input ref={inputRef} id={id} className={styles.graphicInput} type="file" name="graphic"
                   accept={LANTERN_GRAPHIC_TYPES.join(',')} disabled={pending||remove}
                   aria-describedby={`${id}-hint${error?` ${id}-error`:''}`}
                   aria-invalid={!remove&&(Boolean(error)||invalidFields.includes('graphic'))}
                   onChange={event=>{
                       const input=event.currentTarget;
                       const file=input.files?.[0];
                       const message=file?graphicError(file):null;
                       input.setCustomValidity(message??'');
                       setError(message);
                       if(message)input.reportValidity();
                   }}/>
            <small id={`${id}-hint`} className={formStyles.hint}>PNG lub JPEG · maksymalnie 10 MB</small>
            {error&&<span id={`${id}-error`} className={styles.graphicError} role="alert">{error}</span>}
        </div>
        {allowRemove&&<>
            <label className={styles.inline}>
                <input type="checkbox" name="removeGraphic" value="true" checked={remove} disabled={pending}
                       onChange={event=>{
                           const checked=event.currentTarget.checked;
                           if(checked&&inputRef.current){
                               inputRef.current.value='';
                               inputRef.current.setCustomValidity('');
                               setError(null);
                           }
                           setRemove(checked);
                       }}/>
                Usuń grafikę z nowej wersji
            </label>
            <small className={formStyles.hint}>{remove?'Nowa wersja nie będzie zawierać grafiki.':'Bez wyboru nowego pliku dotychczasowa grafika zostanie zachowana.'}</small>
        </>}
    </div>;
}
