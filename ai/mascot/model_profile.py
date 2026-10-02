"""Supported CPU model families and their distinct artifact versions."""
import re


def family(config):
    if config.model_type=='qwen3' and config.hidden_size in [1024,2048]:
        return 'qwen3-'+('0.6b' if config.hidden_size==1024 else '1.7b')
    if config.model_type=='qwen2' and config.hidden_size==1536:
        return 'qwen2.5-1.5b'
    raise ValueError('Unsupported model family')


def valid_version(version, model_family):
    return isinstance(version,str) and re.fullmatch('gamgam-'+re.escape(model_family)+r'-lora-v[0-9]+',version) is not None
