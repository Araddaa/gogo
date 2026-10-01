"""Compare matched raw probes, without treating literal checks as quality approval."""
import argparse
import json
from pathlib import Path
from quality_cases import CASES, check


def compare(before, after):
    if before['system']!=after['system'] or before['sampling']!=after['sampling']:
        raise ValueError('System text and generation settings must match')
    if before.get('userContextApplied',False)!=after.get('userContextApplied',False):
        raise ValueError('User context conditioning must match')
    if before.get('guidanceApplied') or after.get('guidanceApplied'):
        raise ValueError('Compare direct model replies, without rule substitutions')
    controls={row['case']:row for row in before['cases']}
    paired=[]
    for row in after['cases']:
        baseline=controls.get(row['case'])
        if not baseline:continue
        if (baseline['message'],baseline['history'])!=(row['message'],row['history']):
            raise ValueError('A probe question or history changed')
        case=next(case for case in CASES if case['id']==row['case'])
        paired.append({'case':row['case'],'beforeReply':baseline['reply'],'afterReply':row['reply'],
            'beforeChecks':check(case,baseline['reply']),'afterChecks':check(case,row['reply'])})
    if not paired:raise ValueError('No matched probes')
    return {'pairedCases':len(paired),'literalPassesBefore':sum(row['beforeChecks']['passed'] for row in paired),
        'literalPassesAfter':sum(row['afterChecks']['passed'] for row in paired),'humanReviewed':False,
        'productionQualityEstablished':False,
        'notes':'Narrow regression checks only. Read the actual replies for fluency, relevance and unsupported claims.',
        'cases':paired}


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--before',required=True);parser.add_argument('--after',required=True);parser.add_argument('--output',required=True)
    args=parser.parse_args()
    report=compare(json.loads(Path(args.before).read_text(encoding='utf-8')),json.loads(Path(args.after).read_text(encoding='utf-8')))
    Path(args.output).write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({key:value for key,value in report.items() if key!='cases'}))
