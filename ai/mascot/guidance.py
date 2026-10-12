"""Verified interface instructions; returned as RULES, never as model generation."""
import re


def ui_guidance(message):
    text = re.sub(r'\s+', '', message)
    mascot = any(word in text for word in ['감감', '캐릭터', '너를', '네몸', '너도'])
    moving = any(word in text for word in ['옮', '드래그', '마우스', '잡아', '잡을', '들고', '끌어'])
    if mascot and moving and '다트' not in text:
        if any(word in text for word in ['취소', 'Escape', 'escape', '이스케이프']):
            return '끌고 있는 동안 Escape를 누르면 원래 자리로 돌아가. 다시 옮기고 싶으면 내 몸을 잡아줘!'
        if any(word in text for word in ['바뀌', '바꿔', '달라', '영향', '변해', '변하']):
            return '나를 옮기면 화면에서 내 자리만 바뀌어. 게임 진행이나 추천 결과에는 영향을 주지 않아.'
        if any(word in text for word in ['쉬', '휴식']):
            return '쉬고 있을 때도 내 몸을 잡아 옮길 수 있어! 내려놓으면 새 자리에서 별 친구와 계속 쉴게.'
        if any(word in text for word in ['모바일', '손가락', '휴대폰', '터치']):
            return '손가락으로 내 몸을 누른 채 원하는 자리로 끌어줘! 손을 떼면 새 자리에 내려놓을 수 있어.'
        return '마우스로 내 몸을 잡고 원하는 자리로 끌어줘! 손을 떼면 그 자리에 내려놓을 수 있어.'
    if '타로' in text and any(word in text for word in ['순서', '뽑', '진행']):
        return '카드를 섞고 세 더미로 나눈 뒤 세 장을 뽑아봐! 떠나는 마음, 여행의 모습, 만나게 될 곳 순서로 읽어.'
    if any(word in text for word in ['보관', '저장']) and any(word in text for word in ['어디', '어떻게', '방법', '눌', '누르', '하고싶']):
        return '로그인한 뒤 추천 결과에서 여행 보관하기를 눌러봐! 저장한 여행은 보관함에서 다시 볼 수 있어.'
    return None
