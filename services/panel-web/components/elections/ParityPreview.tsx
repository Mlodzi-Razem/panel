import styles from './Elections.module.scss';
import {parityLimits,type RemainingMandates} from './parityLimits';
export function ParityPreview({full,seats,remaining}:{full:number;seats:number;remaining?:RemainingMandates}){
    const limits=parityLimits(full,seats,remaining);
    if(!limits)return null;
    return <div className={`${styles.subcard} ${styles.reveal}`} aria-live="polite">
        <strong>Parytet w tych wyborach</strong><small>Mandaty do obsadzenia: {seats}</small>
        <div className={styles.parityGrid}><div><small>Osoby kobiece</small><strong>maks. {limits.female}</strong></div><div><small>Osoby niekobiece</small><strong>maks. {limits.nonFemale}</strong></div></div>
        <small>Limit całego organu ({full} mandatów): {limits.organCap} osób z jednej grupy.</small>
        {remaining?<small>Uwzględniono osoby już sprawujące mandaty: {remaining.female} kobiecych i {remaining.nonFemale} niekobiecych.</small>:seats<full&&<small>To górna granica dla tych wyborów, przed uwzględnieniem osób już sprawujących mandaty. Rzeczywisty limit w wyborach uzupełniających może być niższy.</small>}
    </div>;
}
