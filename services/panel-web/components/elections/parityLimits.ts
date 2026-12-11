export type RemainingMandates = {female:number;nonFemale:number};
export function parityLimits(full:number,seats:number,remaining?:RemainingMandates){
    if(!Number.isInteger(full)||full<1||full>1000||!Number.isInteger(seats)||seats<1||seats>full)return null;
    const organCap=Math.min(full,Math.floor(full/2)+1);
    const female=Math.min(seats,Math.max(0,organCap-(remaining?.female??0)));
    const nonFemale=Math.min(seats,Math.max(0,organCap-(remaining?.nonFemale??0)));
    return {organCap,female,nonFemale};
}
